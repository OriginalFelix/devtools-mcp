package systems.grebe.devtools.mcp.tasks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.modelcontextprotocol.modern.McpSchema;
import org.junit.jupiter.api.Test;

class TaskStoreTest {

    final TaskStore store = new TaskStore();

    @Test
    void runsWorkAndReportsResult() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        TaskStore.TaskResult created = store.start(() -> {
            await(go);
            return McpSchema.CallToolResult.builder().addContent(TaskStore.text("fertig")).build();
        });
        assertThat(created.resultType()).isEqualTo("task");
        assertThat(store.get(created.taskId()).status()).isEqualTo(TaskStore.Status.working);

        go.countDown();
        TaskStore.TaskResult done = poll(created.taskId());
        assertThat(done.resultType()).isEqualTo("complete");
        assertThat(((McpSchema.TextContent) done.result().content().getFirst()).text()).isEqualTo("fertig");
    }

    @Test
    void toolExceptionIsCompletedWithError() throws Exception {
        TaskStore.TaskResult created = store.start(() -> {
            throw new IllegalStateException("kaputt");
        });
        TaskStore.TaskResult done = poll(created.taskId());
        assertThat(done.status()).isEqualTo(TaskStore.Status.completed);
        assertThat(done.result().isError()).isTrue();
    }

    @Test
    void cancelStopsWorkAndDropsLateResult() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        TaskStore.TaskResult created = store.start(() -> {
            started.countDown();
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
            return McpSchema.CallToolResult.builder().addContent(TaskStore.text("zu spät")).build();
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(store.cancel(created.taskId())).isTrue();
        assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(50);
        TaskStore.TaskResult t = store.get(created.taskId());
        assertThat(t.status()).isEqualTo(TaskStore.Status.cancelled);
        assertThat(t.result()).isNull();
    }

    @Test
    void unknownTask() {
        assertThat(store.get("gibts-nicht")).isNull();
        assertThat(store.cancel("gibts-nicht")).isFalse();
    }

    private TaskStore.TaskResult poll(String id) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            TaskStore.TaskResult t = store.get(id);
            if (t.status() != TaskStore.Status.working) {
                return t;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("Aufgabe nicht fertig: " + id);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
