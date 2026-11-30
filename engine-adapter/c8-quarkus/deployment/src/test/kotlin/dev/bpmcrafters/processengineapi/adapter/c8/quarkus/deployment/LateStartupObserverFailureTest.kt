package dev.bpmcrafters.processengineapi.adapter.c8.quarkus.deployment

import io.quarkus.test.QuarkusUnitTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class LateStartupObserverFailureTest {
  companion object {
    @JvmField
    @RegisterExtension
    val APPLICATION: QuarkusUnitTest = ClientLifecycleTestSupport.application(
      failure = ClientLifecycleTestSupport.StartupFailure.RAW_OBSERVER
    )
  }

  @Test
  fun `late raw startup failure still closes workers before client disposal`() {
    // Arc teardown must clean up even when Quarkus did not install its ShutdownEvent.
  }
}
