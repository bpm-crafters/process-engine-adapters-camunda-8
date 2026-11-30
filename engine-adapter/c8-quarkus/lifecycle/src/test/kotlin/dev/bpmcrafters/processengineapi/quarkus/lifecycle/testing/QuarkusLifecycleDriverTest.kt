package dev.bpmcrafters.processengineapi.quarkus.lifecycle.testing

import dev.bpmcrafters.processengineapi.impl.lifecycle.DefaultProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleContext
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleParticipant
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationPhase
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationRunningEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationStoppingEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessEngineApiLifecycleEvent
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.QuarkusProcessApplicationLifecycleDriver
import dev.bpmcrafters.processengineapi.task.TaskSubscriptionApi
import io.quarkus.runtime.ShutdownEvent
import io.quarkus.runtime.StartupEvent
import jakarta.enterprise.event.Event
import jakarta.enterprise.inject.AmbiguousResolutionException
import jakarta.enterprise.inject.Any.Literal
import jakarta.enterprise.inject.Instance
import jakarta.enterprise.inject.spi.BeanManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class QuarkusLifecycleDriverTest {
  @Test
  fun `absent API and shutdown before startup leave the coordinator untouched`() {
    val fixture = Fixture()
    whenever(fixture.subscriptions.isUnsatisfied).thenReturn(true)
    fixture.driver.shutdown(ShutdownEvent())
    fixture.driver.start(StartupEvent())
    fixture.driver.beforeDestroy("Arc teardown")
    verifyNoInteractions(fixture.lifecycles, fixture.beanManager)
    assertThat(fixture.phases).isEmpty()
  }

  @Test
  fun `ambiguous API does not register callbacks or restart during teardown`() {
    val fixture = Fixture()
    val failure = AmbiguousResolutionException("multiple providers")
    whenever(fixture.subscriptions.get()).thenThrow(failure)
    assertThatThrownBy { fixture.driver.start(StartupEvent()) }.isSameAs(failure)
    fixture.driver.start(StartupEvent())
    fixture.driver.shutdown(ShutdownEvent())
    verifyNoInteractions(fixture.lifecycles, fixture.beanManager)
    assertThat(fixture.phases).isEmpty()
  }

  @Test
  fun `fatal participant discovery failure never starts the coordinator`() {
    val fixture = Fixture()
    val failure = LinkageError("participant metadata unavailable")
    whenever(fixture.beanManager.getBeans(ProcessApplicationLifecycleParticipant::class.java, Literal.INSTANCE))
      .thenThrow(failure)

    assertThatThrownBy { fixture.driver.start(StartupEvent()) }.isSameAs(failure)
    fixture.driver.shutdown(ShutdownEvent())
    fixture.driver.beforeDestroy("Arc teardown")
    fixture.driver.start(StartupEvent())
    assertThat(fixture.phases).isEmpty()
    assertThat(fixture.lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.NOT_STARTED)
  }

  @Test
  fun `reentrant shutdown during startup leaves the actual shutdown intact`() {
    val fixture = Fixture { event, driver ->
      if (event is ProcessApplicationRunningEvent) driver.shutdown(ShutdownEvent())
    }
    fixture.driver.start(StartupEvent())
    fixture.driver.start(StartupEvent())
    fixture.driver.shutdown(ShutdownEvent())
    fixture.driver.beforeDestroy("Arc teardown")
    assertThat(fixture.phases).containsExactly(
      ProcessApplicationPhase.INFRASTRUCTURE_READY, ProcessApplicationPhase.SUBSCRIPTION_REGISTRATION,
      ProcessApplicationPhase.SUBSCRIPTIONS_REGISTERED, ProcessApplicationPhase.RUNNING,
      ProcessApplicationPhase.STOPPING, ProcessApplicationPhase.STOPPED
    )
    assertThat(fixture.lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.STOPPED)
  }

  @ParameterizedTest
  @ValueSource(booleans = [false, true])
  fun `startup failure is preserved and teardown finishes without a second startup`(fatal: Boolean) {
    val failure = if (fatal) AssertionError("startup failure") else IllegalStateException("startup failure")
    val fixture = Fixture { event, _ ->
      if (event is ProcessApplicationRunningEvent) throw failure
      if (event is ProcessApplicationStoppingEvent) error("cleanup failure")
    }
    assertThatThrownBy { fixture.driver.start(StartupEvent()) }.isSameAs(failure)
    assertThat(failure.suppressed.single()).hasStackTraceContaining("cleanup failure")
    fixture.driver.shutdown(ShutdownEvent())
    assertThat(fixture.phases).hasSize(6)
    assertThat(fixture.phases.takeLast(3)).containsExactly(
      ProcessApplicationPhase.RUNNING, ProcessApplicationPhase.STOPPING, ProcessApplicationPhase.STOPPED
    )
    assertThat(fixture.lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.STOPPED)
  }

  @Test
  fun `an unrecorded Error from a manually registered participant is not replayed`() {
    val fixture = Fixture()
    val failure = AssertionError("unmanaged failure")
    var callbacks = 0
    fixture.lifecycle.register(object : ProcessApplicationLifecycleParticipant {
      override fun getPhase() = ProcessApplicationPhase.RUNNING

      override fun onPhase(context: ProcessApplicationLifecycleContext) {
        callbacks++
        throw failure
      }
    })
    assertThatThrownBy { fixture.driver.start(StartupEvent()) }.isSameAs(failure)
    fixture.driver.beforeDestroy("Arc teardown")
    assertThat(callbacks).isEqualTo(1)
    assertThat(fixture.phases).endsWith(ProcessApplicationPhase.SUBSCRIPTIONS_REGISTERED)
    assertThat(fixture.lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.SUBSCRIPTIONS_REGISTERED)
  }

  @Test
  fun `Arc teardown attempts cleanup without masking an unrelated startup failure`() {
    val fixture = Fixture { event, _ ->
      if (event is ProcessApplicationStoppingEvent) error("cleanup failure")
    }
    fixture.driver.start(StartupEvent())
    fixture.driver.beforeDestroy("Arc teardown")
    fixture.driver.shutdown(ShutdownEvent())
    assertThat(fixture.phases.takeLast(3)).containsExactly(
      ProcessApplicationPhase.RUNNING, ProcessApplicationPhase.STOPPING, ProcessApplicationPhase.STOPPED
    )
    assertThat(fixture.lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.STOPPED)
  }

  private class Fixture(
    onEvent: (ProcessEngineApiLifecycleEvent, QuarkusProcessApplicationLifecycleDriver) -> Unit = { _, _ -> }
  ) {
    val lifecycle = DefaultProcessApplicationLifecycle()
    val lifecycles = mock<Instance<ProcessApplicationLifecycle>>()
    val subscriptions = mock<Instance<TaskSubscriptionApi>>()
    val beanManager = mock<BeanManager>()
    private val events = mock<Event<ProcessEngineApiLifecycleEvent>>()
    val phases = mutableListOf<Int>()
    val driver = QuarkusProcessApplicationLifecycleDriver(lifecycles, subscriptions, mock(), beanManager, events)

    init {
      whenever(lifecycles.get()).thenReturn(lifecycle)
      whenever(subscriptions.get()).thenReturn(TestSubscriptions())
      whenever(beanManager.getBeans(ProcessApplicationLifecycleParticipant::class.java, Literal.INSTANCE))
        .thenReturn(emptySet())
      doAnswer {
        val event = it.getArgument<ProcessEngineApiLifecycleEvent>(0)
        phases.add(event.context.getPhase())
        onEvent(event, driver)
        null
      }.whenever(events).fire(any())
    }
  }
}
