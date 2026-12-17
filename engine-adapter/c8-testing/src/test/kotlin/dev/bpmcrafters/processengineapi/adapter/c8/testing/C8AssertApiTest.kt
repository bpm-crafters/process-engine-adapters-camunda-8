package dev.bpmcrafters.processengineapi.adapter.c8.testing

import dev.bpmcrafters.processengineapi.testing.config.ProcessTestPollingConfiguration
import io.camunda.client.CamundaClient
import io.camunda.client.api.CamundaFuture
import io.camunda.client.api.search.filter.ElementInstanceFilter
import io.camunda.client.api.search.request.ElementInstanceSearchRequest
import io.camunda.client.api.search.response.ElementInstance
import io.camunda.client.api.search.response.SearchResponse
import io.camunda.client.impl.search.response.ElementInstanceImpl
import io.camunda.client.impl.search.response.SearchResponseImpl
import io.camunda.client.protocol.rest.ElementInstanceResult
import io.camunda.client.protocol.rest.ElementInstanceStateEnum
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.awaitility.core.ConditionTimeoutException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Duration
import java.util.function.Consumer

class C8AssertApiTest {

  private val client = mock<CamundaClient>()
  private val assertions = C8AssertApi(
    client,
    C8QueryApi(client, mock()),
    ProcessTestPollingConfiguration(Duration.ofMillis(10), Duration.ofMillis(500)),
  )

  @Test
  fun `should issue a fresh search until the active element is visible`() {
    val activeElement = ElementInstanceImpl(
      ElementInstanceResult()
        .processInstanceKey(PROCESS_INSTANCE_ID)
        .elementId(ELEMENT_ID)
        .state(ElementInstanceStateEnum.ACTIVE),
    )
    val emptyRequest = searchRequest(emptyList())
    val activeRequest = searchRequest(listOf(activeElement))
    whenever(client.newElementInstanceSearchRequest()).thenReturn(emptyRequest, activeRequest)

    assertions.processWaitsInElement(PROCESS_INSTANCE_ID, ELEMENT_ID, emptyMap())

    verify(client, times(2)).newElementInstanceSearchRequest()
    verify(emptyRequest).send()
    verify(activeRequest).send()
  }

  @Test
  @Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
  fun `should report the process and element when the element never becomes visible`() {
    val emptyRequest = searchRequest(emptyList())
    whenever(client.newElementInstanceSearchRequest()).thenReturn(emptyRequest)

    assertThatThrownBy { assertions.processWaitsInElement(PROCESS_INSTANCE_ID, ELEMENT_ID, emptyMap()) }
      .isInstanceOf(ConditionTimeoutException::class.java)
      .hasMessageContaining(PROCESS_INSTANCE_ID)
      .hasMessageContaining(ELEMENT_ID)

    verify(client, atLeast(2)).newElementInstanceSearchRequest()
    verify(emptyRequest, atLeast(2)).send()
  }

  @Test
  fun `should propagate a client exception without retrying`() {
    val failure = IllegalArgumentException("Invalid element search")
    whenever(client.newElementInstanceSearchRequest()).thenThrow(failure)

    assertThatThrownBy { assertions.processWaitsInElement(PROCESS_INSTANCE_ID, ELEMENT_ID, emptyMap()) }
      .isSameAs(failure)

    verify(client).newElementInstanceSearchRequest()
  }

  private fun searchRequest(elements: List<ElementInstance>): ElementInstanceSearchRequest {
    val future = mock<CamundaFuture<SearchResponse<ElementInstance>>>()
    whenever(future.join()).thenReturn(SearchResponseImpl(elements, null))

    val request = mock<ElementInstanceSearchRequest>()
    whenever(request.filter(any<Consumer<ElementInstanceFilter>>())).thenReturn(request)
    whenever(request.send()).thenReturn(future)
    return request
  }

  companion object {
    private const val PROCESS_INSTANCE_ID = "2251799813685324"
    private const val ELEMENT_ID = "received_signal"
  }
}
