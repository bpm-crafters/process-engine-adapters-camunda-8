package dev.bpmcrafters.processengineapi.quarkus.lifecycle.testing

import dev.bpmcrafters.processengineapi.impl.lifecycle.DefaultProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycle
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleContext
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleParticipant
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationPhase
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessEngineApiLifecycleEvent
import dev.bpmcrafters.processengineapi.task.TaskSubscriptionApi
import io.quarkus.test.QuarkusUnitTest
import jakarta.annotation.PostConstruct
import jakarta.enterprise.event.Observes
import jakarta.enterprise.inject.AmbiguousResolutionException
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

internal object StandaloneLifecycleTestSupport {
  fun application(vararg classes: Class<*>): QuarkusUnitTest = QuarkusUnitTest()
    .withAdditionalDependency { archive ->
      archive.addPackage(ProcessEngineApiLifecycleEvent::class.java.packageName)
        .addAsManifestResource("META-INF/beans.xml", "beans.xml")
    }
    // Quarkus reloads the test class, including the extension field's initializer, from this archive.
    .withApplicationRoot { it.addClasses(StandaloneLifecycleTestSupport::class.java, *classes) }
}

class OverriddenLifecycleTest {
  companion object {
    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = StandaloneLifecycleTestSupport.application(
      ApplicationLifecycle::class.java, TestSubscriptions::class.java, TestSubscription::class.java
    )
  }

  @field:Inject lateinit var lifecycle: ProcessApplicationLifecycle

  @Test
  fun `application coordinator replaces the default and is driven by Quarkus`() {
    assertThat(lifecycle).isInstanceOf(ApplicationLifecycle::class.java)
    assertThat(lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.RUNNING)
  }
}

@Singleton
class ApplicationLifecycle : ProcessApplicationLifecycle by DefaultProcessApplicationLifecycle()

class MissingSubscriptionApiTest {
  companion object {
    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = StandaloneLifecycleTestSupport.application(InactiveParticipant::class.java)
  }

  @field:Inject lateinit var lifecycle: ProcessApplicationLifecycle

  @Test
  fun `no subscription API leaves the coordinator and participants inactive`() {
    assertThat(lifecycle.getPhase()).isEqualTo(ProcessApplicationPhase.NOT_STARTED)
  }
}

@Singleton
class InactiveParticipant : ProcessApplicationLifecycleParticipant {
  @PostConstruct
  fun init() {
    error("No participant should be created without a subscription API")
  }

  override fun getPhase() = ProcessApplicationPhase.RUNNING

  override fun onPhase(context: ProcessApplicationLifecycleContext): Unit =
    error("No participant should be invoked without a subscription API")

  fun observe(@Observes event: ProcessEngineApiLifecycleEvent): Unit =
    error("No lifecycle event should be fired without a subscription API")
}

class AmbiguousSubscriptionApiTest {
  companion object {
    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = StandaloneLifecycleTestSupport.application(
      TestSubscriptions::class.java, TestSubscription::class.java, SecondSubscriptionApi::class.java
    )
      .assertException { error ->
        assertThat(generateSequence(error) { it.cause }.any { it is AmbiguousResolutionException }).isTrue()
      }
  }

  @Test
  fun `ambiguous subscription providers fail startup instead of selecting one`() {
    // QuarkusUnitTest asserts startup failed with AmbiguousResolutionException.
  }
}

@Singleton
class SecondSubscriptionApi : TaskSubscriptionApi by TestSubscriptions()
