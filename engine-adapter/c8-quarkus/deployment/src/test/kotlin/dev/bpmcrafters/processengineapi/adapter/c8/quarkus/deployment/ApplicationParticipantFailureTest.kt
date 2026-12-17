package dev.bpmcrafters.processengineapi.adapter.c8.quarkus.deployment

import io.quarkus.test.QuarkusUnitTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ApplicationParticipantFailureTest {
  companion object {
    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = ClientLifecycleTestSupport.application(
      failure = ClientLifecycleTestSupport.StartupFailure.PARTICIPANT
    )
  }

  @Test
  fun `fatal application failures do not repeat startup or prevent worker cleanup before client disposal`() {
    // The extension checks the original exception and verifies rollback exactly once after undeploy.
  }
}
