package dev.bpmcrafters.processengineapi.quarkus.lifecycle.testing

import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleContext
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleParticipant
import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationPhase
import io.quarkus.test.QuarkusUnitTest
import jakarta.annotation.PreDestroy
import jakarta.annotation.Priority
import jakarta.enterprise.context.Dependent
import jakarta.inject.Inject
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

class FailedParticipantSetupTest {
  companion object {
    private val events = Path.of(System.getProperty("java.io.tmpdir"), "quarkus-pea-setup-${UUID.randomUUID()}.events")

    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = StandaloneLifecycleTestSupport.application(
      TestSubscriptions::class.java, TestSubscription::class.java, TestEvents::class.java,
      EarlierDependentParticipant::class.java, InvalidDependentParticipant::class.java
    )
      .overrideRuntimeConfigKey("test.lifecycle.events", events.toString())
      .setBeforeAllCustomizer { Files.createFile(events) }
      .assertException { error ->
        val original = generateSequence(error) { it.cause }.firstOrNull { it.message == "participant-phase-failure" }
        assertThat(original).isInstanceOf(IllegalStateException::class.java)
        // Arc logs @PreDestroy failures instead of propagating them from InstanceHandle.destroy().
        assertThat(original).hasNoSuppressedExceptions()
      }
      .setAfterUndeployListener {
        assertThat(Files.readAllLines(events)).containsExactly("get-phase", "invalid-destroyed", "earlier-destroyed")
      }
      .setAfterAllCustomizer { Files.deleteIfExists(events) }
  }

  @Test
  fun `failed participant setup releases acquired dependent participants once without starting`() {
    // The extension verifies both the preserved exception and the teardown sequence.
  }
}

@Dependent
@Priority(10)
class EarlierDependentParticipant @Inject constructor(private val events: TestEvents) : ProcessApplicationLifecycleParticipant {
  override fun getPhase() = ProcessApplicationPhase.RUNNING

  override fun onPhase(context: ProcessApplicationLifecycleContext) = events.record("unexpected-callback")

  @PreDestroy
  fun destroy() = events.record("earlier-destroyed")
}

@Dependent
class InvalidDependentParticipant @Inject constructor(private val events: TestEvents) : ProcessApplicationLifecycleParticipant {
  override fun getPhase(): Int {
    events.record("get-phase")
    error("participant-phase-failure")
  }

  override fun onPhase(context: ProcessApplicationLifecycleContext) = events.record("unexpected-callback")

  @PreDestroy
  fun destroy() {
    events.record("invalid-destroyed")
    error("participant-destroy-failure")
  }
}
