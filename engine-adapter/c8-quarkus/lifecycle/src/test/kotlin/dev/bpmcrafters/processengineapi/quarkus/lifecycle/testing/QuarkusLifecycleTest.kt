package dev.bpmcrafters.processengineapi.quarkus.lifecycle.testing

import dev.bpmcrafters.processengineapi.Empty
import dev.bpmcrafters.processengineapi.MetaInfo
import dev.bpmcrafters.processengineapi.MetaInfoAware
import dev.bpmcrafters.processengineapi.impl.lifecycle.DefaultProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleContext
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleParticipant
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationPhase
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationInfrastructureReadyEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationRunningEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationStoppedEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationStoppingEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessEngineApiLifecycleEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.TaskSubscriptionRegistrationEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.TaskSubscriptionsRegisteredEvent
import dev.bpmcrafters.processengineapi.task.SubscribeForTaskCmd
import dev.bpmcrafters.processengineapi.task.TaskHandler
import dev.bpmcrafters.processengineapi.task.TaskSubscription
import dev.bpmcrafters.processengineapi.task.TaskSubscriptionApi
import dev.bpmcrafters.processengineapi.task.TaskTerminationHandler
import dev.bpmcrafters.processengineapi.task.TaskType
import dev.bpmcrafters.processengineapi.task.UnsubscribeFromTaskCmd
import io.quarkus.arc.lookup.LookupIfProperty
import io.quarkus.test.QuarkusUnitTest
import jakarta.annotation.Priority
import jakarta.annotation.PreDestroy
import jakarta.enterprise.context.Dependent
import jakarta.enterprise.event.Observes
import jakarta.enterprise.inject.Alternative
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.microprofile.config.Config
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.util.UUID
import java.util.concurrent.CompletableFuture.completedFuture

class QuarkusLifecycleTest {
  companion object {
    private val events = Path.of(System.getProperty("java.io.tmpdir"), "quarkus-pea-${UUID.randomUUID()}.events")

    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = StandaloneLifecycleTestSupport.application(
      TestSubscriptions::class.java, TestSubscription::class.java, TestRegistration::class.java, TestEvents::class.java,
      EarlyParticipant::class.java, DeliveryParticipant::class.java, AfterDeliveryParticipant::class.java,
      StoppedParticipant::class.java, SuppressedParticipant::class.java
    )
      .overrideRuntimeConfigKey("test.lifecycle.suppressed-participant", "disabled")
      .overrideRuntimeConfigKey("test.lifecycle.events", events.toString())
      .setBeforeAllCustomizer { Files.createFile(events) }
      .setAfterUndeployListener {
        assertThat(Files.readAllLines(events)).containsExactly(
          "infrastructure-ready", "custom-phase", "registration", "subscriptions-registered",
          "delivery", "after-delivery", "running", "stopping", "release-resources", "stopped",
          "dependent-destroyed"
        )
      }
      .setAfterAllCustomizer { Files.deleteIfExists(events) }
  }

  @field:Inject lateinit var lifecycle: ProcessApplicationLifecycle
  @field:Inject lateinit var subscriptions: TestSubscriptions
  @field:Inject lateinit var testEvents: TestEvents

  @Test
  fun `standalone bridge fires one typed event per boundary around ordered CDI participants`() {
    assertThat(lifecycle).isInstanceOf(DefaultProcessApplicationLifecycle::class.java)
    assertThat(lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.RUNNING)
    assertThat(subscriptions.registered).isTrue()
    assertThat(testEvents.read()).containsExactly(
      "infrastructure-ready", "custom-phase", "registration", "subscriptions-registered",
      "delivery", "after-delivery", "running"
    )
  }
}

@Singleton
class TestSubscriptions : TaskSubscriptionApi {
  private val handle = TestSubscription()
  var registered = false
    private set

  override fun getSupportedRestrictions() = emptySet<String>()
  override fun meta(instance: MetaInfoAware): MetaInfo = error("Not used in this test")

  override fun subscribeForTask(cmd: SubscribeForTaskCmd) = completedFuture<TaskSubscription>(handle).also {
    check(!registered)
    registered = true
  }

  override fun unsubscribe(cmd: UnsubscribeFromTaskCmd) = completedFuture(Empty).also {
    check(registered && cmd.subscription === handle)
    registered = false
  }
}

class TestSubscription : TaskSubscription

@Singleton
class TestRegistration @Inject constructor(private val expected: TestSubscriptions, private val events: TestEvents) {
  private var handle: TaskSubscription? = null

  fun infrastructureReady(@Observes event: ProcessApplicationInfrastructureReadyEvent) =
    record(event, ProcessApplicationPhase.INFRASTRUCTURE_READY, "infrastructure-ready")

  fun register(@Observes event: TaskSubscriptionRegistrationEvent) {
    assertThat(event.context.getTaskSubscriptionApi()).isSameAs(expected)
    handle = event.context.getTaskSubscriptionApi().subscribeForTask(SubscribeForTaskCmd(
      emptyMap(), TaskType.EXTERNAL, "example", emptySet(), TaskHandler { _, _ -> }, TaskTerminationHandler { }
    )).join()
    record(event, ProcessApplicationPhase.SUBSCRIPTION_REGISTRATION, "registration")
  }

  fun registrationsComplete(@Observes event: TaskSubscriptionsRegisteredEvent) {
    assertThat(expected.registered).isTrue()
    record(event, ProcessApplicationPhase.SUBSCRIPTIONS_REGISTERED, "subscriptions-registered")
  }

  fun running(@Observes event: ProcessApplicationRunningEvent) =
    record(event, ProcessApplicationPhase.RUNNING, "running")

  fun stopping(@Observes event: ProcessApplicationStoppingEvent) {
    expected.unsubscribe(UnsubscribeFromTaskCmd(checkNotNull(handle))).join()
    record(event, ProcessApplicationPhase.STOPPING, "stopping")
  }

  fun stopped(@Observes event: ProcessApplicationStoppedEvent) {
    assertThat(expected.registered).isFalse()
    record(event, ProcessApplicationPhase.STOPPED, "stopped")
  }

  private fun record(event: ProcessEngineApiLifecycleEvent, phase: Int, marker: String) {
    assertThat(event.context.getPhase()).isEqualTo(phase)
    events.record(marker)
  }
}

@Singleton
class TestEvents @Inject constructor(config: Config) {
  private val path = Path.of(config.getValue("test.lifecycle.events", String::class.java))

  fun record(event: String) {
    Files.writeString(path, "$event\n", APPEND)
  }

  fun read(): List<String> = Files.readAllLines(path)
}

@Singleton
class EarlyParticipant @Inject constructor(private val events: TestEvents) : ProcessApplicationLifecycleParticipant {
  override fun getPhase() = ProcessApplicationPhase.INFRASTRUCTURE_READY + 1

  override fun onPhase(context: ProcessApplicationLifecycleContext) {
    assertThat(context.getPhase()).isEqualTo(getPhase())
    events.record("custom-phase")
  }
}

@Singleton
@Alternative
@Priority(10)
class DeliveryParticipant @Inject constructor(private val events: TestEvents) : ProcessApplicationLifecycleParticipant {
  override fun getPhase() = ProcessApplicationPhase.RUNNING

  override fun onPhase(context: ProcessApplicationLifecycleContext) = events.record("delivery")
}

@Dependent
class AfterDeliveryParticipant @Inject constructor(private val events: TestEvents) : ProcessApplicationLifecycleParticipant {
  override fun getPhase() = ProcessApplicationPhase.RUNNING

  override fun onPhase(context: ProcessApplicationLifecycleContext) = events.record("after-delivery")

  @PreDestroy
  fun destroy() = events.record("dependent-destroyed")
}

@Singleton
class StoppedParticipant @Inject constructor(private val events: TestEvents) : ProcessApplicationLifecycleParticipant {
  override fun getPhase() = ProcessApplicationPhase.STOPPED

  override fun onPhase(context: ProcessApplicationLifecycleContext) = events.record("release-resources")
}

@Singleton
@LookupIfProperty(name = "test.lifecycle.suppressed-participant", stringValue = "enabled")
class SuppressedParticipant : ProcessApplicationLifecycleParticipant {
  override fun getPhase(): Int = error("A lookup-suppressed participant must not be registered")

  override fun onPhase(context: ProcessApplicationLifecycleContext): Unit =
    error("A lookup-suppressed participant must not run")
}
