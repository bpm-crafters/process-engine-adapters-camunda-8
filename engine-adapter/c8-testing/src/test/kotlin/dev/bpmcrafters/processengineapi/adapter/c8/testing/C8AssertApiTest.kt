package dev.bpmcrafters.processengineapi.adapter.c8.testing

import dev.bpmcrafters.processengineapi.task.TaskInformation
import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.awaitility.core.ConditionTimeoutException
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.time.Duration

class C8AssertApiTest {

  private val task = TaskInformation("4711", emptyMap())
  private val query = mock<C8QueryApi>()
  private val assertions = C8AssertApi(
    client = mock(),
    query = query,
    polling = ProcessTestPollingConfiguration(pollInterval = Duration.ofMillis(10), timeout = Duration.ofMillis(500)),
  )

  @Test
  fun `keeps polling until the user task appears`() {
    doReturn(emptyList<TaskInformation>(), emptyList<TaskInformation>(), listOf(task))
      .`when`(query).findUserTasks(anyOrNull(), any(), anyOrNull())

    assertThat(assertions.processWaitsInUserTask("1", "approval", emptyMap(), null)).isEqualTo(task)
  }

  @Test
  fun `reports the last mismatch when the user task never appears`() {
    doReturn(emptyList<TaskInformation>())
      .`when`(query).findUserTasks(anyOrNull(), any(), anyOrNull())

    assertThatThrownBy { assertions.processWaitsInUserTask("1", "approval", emptyMap(), null) }
      .isInstanceOf(ConditionTimeoutException::class.java)
      .hasRootCauseMessage("Expected exactly one task but found 0: []")
  }
}
