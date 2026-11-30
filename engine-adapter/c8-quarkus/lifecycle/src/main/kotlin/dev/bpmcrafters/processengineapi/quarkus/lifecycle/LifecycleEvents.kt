package dev.bpmcrafters.processengineapi.quarkus.lifecycle

import dev.bpmcrafters.processengineapi.lifecycle.ProcessApplicationLifecycleContext
import dev.bpmcrafters.processengineapi.lifecycle.TaskSubscriptionRegistrationContext

sealed interface ProcessEngineApiLifecycleEvent {
  val context: ProcessApplicationLifecycleContext
}

class ProcessApplicationInfrastructureReadyEvent(override val context: ProcessApplicationLifecycleContext) :
  ProcessEngineApiLifecycleEvent

/** Register subscriptions synchronously with the API provided by [context]. */
class TaskSubscriptionRegistrationEvent(override val context: TaskSubscriptionRegistrationContext) :
  ProcessEngineApiLifecycleEvent

class TaskSubscriptionsRegisteredEvent(override val context: ProcessApplicationLifecycleContext) :
  ProcessEngineApiLifecycleEvent

class ProcessApplicationRunningEvent(override val context: ProcessApplicationLifecycleContext) :
  ProcessEngineApiLifecycleEvent

/** Release application subscriptions after the delivery participants have attempted to stop. */
class ProcessApplicationStoppingEvent(override val context: ProcessApplicationLifecycleContext) :
  ProcessEngineApiLifecycleEvent

class ProcessApplicationStoppedEvent(override val context: ProcessApplicationLifecycleContext) :
  ProcessEngineApiLifecycleEvent
