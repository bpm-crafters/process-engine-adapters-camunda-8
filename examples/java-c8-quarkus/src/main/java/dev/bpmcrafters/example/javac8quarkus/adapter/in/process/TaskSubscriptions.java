package dev.bpmcrafters.example.javac8quarkus.adapter.in.process;

import dev.bpmcrafters.processengineapi.quarkus.lifecycle.ProcessApplicationStoppingEvent;
import dev.bpmcrafters.processengineapi.quarkus.lifecycle.TaskSubscriptionRegistrationEvent;
import dev.bpmcrafters.processengineapi.task.*;
import dev.bpmcrafters.processengineapi.task.support.UserTaskSupport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class TaskSubscriptions {
  private final ServiceTaskCompletionApi completion;
  private final UserTaskSupport users = new UserTaskSupport();
  private final List<TaskSubscription> registered = new ArrayList<>();
  private TaskSubscriptionApi subscriptions;

  public TaskSubscriptions(final ServiceTaskCompletionApi completion) {
    this.completion = completion;
  }

  public void start(@Observes final TaskSubscriptionRegistrationEvent event) {
    subscriptions = event.getContext().getTaskSubscriptionApi();
    register("execute-action-external");
    register("send-message-external");
    registered.add(subscriptions.subscribeForTask(new SubscribeForTaskCmd(Map.of(), TaskType.USER,
        null, null, users::onTaskDelivery, users::onTaskRemoval)).join());
  }

  private void register(final String topic) {
    registered.add(subscriptions.subscribeForTask(new SubscribeForTaskCmd(Map.of(), TaskType.EXTERNAL,
        topic, null, (task, payload) -> handle(topic, task, payload),
        (TaskInformation task) -> {})).join());
  }

  public UserTaskSupport users() {
    return users;
  }

  public void stop(@Observes final ProcessApplicationStoppingEvent event) {
    if (subscriptions == null) {
      return;
    }
    final var api = subscriptions;
    subscriptions = null;
    Throwable failure = null;
    for (final var subscription : registered) {
      try {
        api.unsubscribe(new UnsubscribeFromTaskCmd(subscription)).join();
      } catch (final RuntimeException | Error unsubscribeFailure) {
        if (failure == null) {
          failure = unsubscribeFailure;
        } else if (failure != unsubscribeFailure) {
          failure.addSuppressed(unsubscribeFailure);
        }
      }
    }
    registered.clear();
    if (failure instanceof RuntimeException exception) {
      throw exception;
    }
    if (failure instanceof Error error) {
      throw error;
    }
  }

  void handle(final String topic, final TaskInformation task, final Map<String, ?> payload) {
    try {
      if (topic.equals("execute-action-external") && ((Integer) payload.get("intValue")) % 42 == 0) {
        completion.completeTaskByError(new CompleteTaskByErrorCmd(
            task.getTaskId(), "action_error", "The answer is a multiple of 42", Map::of)).join();
        return;
      }
      final var result = new HashMap<String, Object>(payload);
      result.put(topic.equals("execute-action-external") ? "action1" : "action2",
          topic.equals("execute-action-external") ? "value1" : "value2");
      completion.completeTask(new CompleteTaskCmd(task.getTaskId(), () -> result)).join();
    } catch (final Exception failure) {
      final var retries = task.getMetaValueAsInt(TaskInformation.RETRIES);
      completion.failTask(new FailTaskCmd(task.getTaskId(), failure.toString(), null,
          retries == null ? null : Math.max(0, retries - 1), null)).join();
    }
  }
}
