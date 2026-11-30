package dev.bpmcrafters.processengineapi.quarkus.lifecycle

import dev.bpmcrafters.processengineapi.impl.lifecycle.DefaultProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleContext
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleParticipant
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationPhase
import dev.bpmcrafters.processengineapi.lifecycle.TaskSubscriptionRegistrationContext
import dev.bpmcrafters.processengineapi.task.TaskSubscriptionApi
import io.github.oshai.kotlinlogging.KotlinLogging
import io.quarkus.arc.Arc
import io.quarkus.arc.DefaultBean
import io.quarkus.arc.InjectableBean
import io.quarkus.arc.InstanceHandle
import io.quarkus.runtime.ShutdownEvent
import io.quarkus.runtime.StartupEvent
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.context.BeforeDestroyed
import jakarta.enterprise.context.Dependent
import jakarta.enterprise.event.Event
import jakarta.enterprise.event.Observes
import jakarta.enterprise.event.Reception.IF_EXISTS
import jakarta.enterprise.inject.Any as AnyQualifier
import jakarta.enterprise.inject.Instance
import jakarta.enterprise.inject.Produces
import jakarta.enterprise.inject.spi.BeanManager
import jakarta.inject.Inject
import jakarta.inject.Singleton

private val logger = KotlinLogging.logger {}

@Singleton
internal class QuarkusProcessApplicationLifecycleDriver @Inject constructor(
  private val lifecycles: Instance<ProcessApplicationLifecycle>,
  private val subscriptions: Instance<TaskSubscriptionApi>,
  // Keep matching beans from Arc's unused-bean removal, but do not use CDI disambiguation to enumerate them.
  @Suppress("UNUSED_PARAMETER") @AnyQualifier participantLookup: Instance<ProcessApplicationLifecycleParticipant>,
  private val beanManager: BeanManager,
  private val events: Event<ProcessEngineApiLifecycleEvent>
) {
  private var startupAttempted = false
  private var starting = false
  private var activeLifecycle: ProcessApplicationLifecycle? = null
  private val dependentParticipants = mutableListOf<InstanceHandle<ProcessApplicationLifecycleParticipant>>()

  // Preserve ordering relative to default-priority Quarkus startup and shutdown observers.
  fun start(@Observes @Priority(3000) event: StartupEvent) {
    if (startupAttempted || subscriptions.isUnsatisfied) return
    startupAttempted = true
    val context = TaskSubscriptionRegistrationContext(subscriptions.get())
    val lifecycle = lifecycles.get()
    try {
      startLifecycle(lifecycle, context)
    } catch (failure: Throwable) {
      if (failure is Error && activeLifecycle != null && lifecycle.getPhase() < ProcessApplicationPhase.RUNNING) {
        // A raw Error outside the CDI bindings can leave startup unrecorded in the coordinator.
        // In that case a transition to STOPPED could repeat startup.
        activeLifecycle = null
      }
      val original = if (failure is ParticipantError) failure.original else failure
      stop(original)
      throw original
    }
  }

  private fun startLifecycle(
    lifecycle: ProcessApplicationLifecycle,
    context: TaskSubscriptionRegistrationContext
  ) {
    starting = true
    try {
      registerParticipants(lifecycle)
      activeLifecycle = lifecycle
      lifecycle.transitionTo(ProcessApplicationPhase.RUNNING, context)
    } finally {
      starting = false
    }
  }

  fun shutdown(@Observes @Priority(2000) event: ShutdownEvent) = stop()

  // Arc only installs the ShutdownEvent after StartupEvent dispatch succeeds.
  // On aborted startup, stop before Arc starts disposing application and singleton beans.
  fun beforeDestroy(
    @Observes(notifyObserver = IF_EXISTS) @BeforeDestroyed(ApplicationScoped::class) @Priority(2000) event: Any
  ) {
    try {
      stop()
    } catch (failure: Throwable) {
      logger.error(failure) { "PROCESS-ENGINE-API-QUARKUS-001: Process application lifecycle cleanup failed during CDI teardown." }
    }
  }

  private fun stop(original: Throwable? = null) {
    // A synchronously reentrant shutdown request cannot advance the coordinator during startup.
    if (starting) return
    val lifecycle = activeLifecycle
    activeLifecycle = null
    val handles = dependentParticipants.toList()
    dependentParticipants.clear()
    var failure = original
    fun attempt(action: () -> Unit) {
      try {
        action()
      } catch (cleanupFailure: Throwable) {
        val first = failure
        if (first == null) failure = cleanupFailure
        else if (first !== cleanupFailure) first.addSuppressed(cleanupFailure)
      }
    }
    if (lifecycle != null) attempt { lifecycle.transitionTo(ProcessApplicationPhase.STOPPED) }
    handles.asReversed().forEach { attempt(it::destroy) }
    if (original == null) failure?.let { throw it }
  }

  private fun registerParticipants(lifecycle: ProcessApplicationLifecycle) {
    // Alternatives are additive here: an enabled alternative must not replace other participants.
    beanManager.getBeans(ProcessApplicationLifecycleParticipant::class.java, AnyQualifier.Literal.INSTANCE)
      .asSequence()
      .map { it as InjectableBean<*> }
      .filter { !it.isSuppressed && it.isActive }
      .sortedWith(compareByDescending<InjectableBean<*>> { it.priority }
        .thenBy { it.beanClass.name }
        .thenBy { it.identifier })
      .forEach { bean ->
        @Suppress("UNCHECKED_CAST")
        val handle = Arc.requireContainer().instance(bean as InjectableBean<ProcessApplicationLifecycleParticipant>)
        if (bean.scope == Dependent::class.java) dependentParticipants.add(handle)
        val participant = handle.get()
        lifecycle.register(phaseParticipant(participant.getPhase(), participant::onPhase))
      }
    listOf(
      eventParticipant(ProcessApplicationPhase.INFRASTRUCTURE_READY, ::ProcessApplicationInfrastructureReadyEvent),
      eventParticipant(ProcessApplicationPhase.SUBSCRIPTION_REGISTRATION) {
        TaskSubscriptionRegistrationEvent(it as TaskSubscriptionRegistrationContext)
      },
      eventParticipant(ProcessApplicationPhase.SUBSCRIPTIONS_REGISTERED, ::TaskSubscriptionsRegisteredEvent),
      eventParticipant(ProcessApplicationPhase.RUNNING, ::ProcessApplicationRunningEvent),
      eventParticipant(ProcessApplicationPhase.STOPPING, ::ProcessApplicationStoppingEvent),
      eventParticipant(ProcessApplicationPhase.STOPPED, ::ProcessApplicationStoppedEvent)
    ).forEach(lifecycle::register)
  }

  private fun eventParticipant(
    phase: Int,
    event: (ProcessApplicationLifecycleContext) -> ProcessEngineApiLifecycleEvent
  ): ProcessApplicationLifecycleParticipant = phaseParticipant(phase) { events.fire(event(it)) }

  private fun phaseParticipant(
    phase: Int,
    action: (ProcessApplicationLifecycleContext) -> Unit
  ): ProcessApplicationLifecycleParticipant = object : ProcessApplicationLifecycleParticipant {
    override fun getPhase() = phase

    override fun onPhase(context: ProcessApplicationLifecycleContext) {
      try {
        action(context)
      } catch (error: Error) {
        // The 1.8 coordinator tracks Exceptions, not Errors, for failed startup and continued cleanup.
        throw ParticipantError(error)
      }
    }
  }

  private class ParticipantError(val original: Error) : RuntimeException(original)
}

@Singleton
internal class ProcessApplicationLifecycleProducer {
  @Produces
  @DefaultBean
  @Singleton
  fun lifecycle(): ProcessApplicationLifecycle = DefaultProcessApplicationLifecycle()
}
