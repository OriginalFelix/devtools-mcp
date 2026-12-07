package systems.grebe.devtools.mcp.backend.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import graphql.ExecutionResult;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.graphql.execution.ConnectionTypeDefinitionConfigurer;
import org.springframework.graphql.execution.GraphQlSource;
import systems.grebe.devtools.mcp.api.SettingsSnapshot;

class RevisionWiringTest {

    private static final long MILLIS = 1_796_000_000_123L; // nach 2026, passt nicht in Int

    @Test
    void currentVersionSendsMillisecondsAsLong() {
        assertThat(revision(ApiConfig.LONG_REVISION)).isEqualTo(MILLIS);
    }

    @Test
    void olderVersionsSendSecondsAsInt() {
        assertThat(revision(ApiConfig.LONG_REVISION - 1)).isEqualTo((int) (MILLIS / 1000));
        assertThat(revision(0)).isEqualTo((int) (MILLIS / 1000));
    }

    private static Object revision(int version) {
        SettingsSnapshot snapshot = new SettingsSnapshot(1, "Work", List.of(), MILLIS);
        GraphQlSource source = GraphQlSource.schemaResourceBuilder()
                .schemaResources(ApiSchemas.resources(version).toArray(Resource[]::new))
                .configureTypeDefinitions(new ConnectionTypeDefinitionConfigurer())
                .configureRuntimeWiring(w -> w.type("Query", t -> t.dataFetcher("settings", env -> snapshot)))
                .configureRuntimeWiring(ApiConfig.revisionWiring(version))
                .build();
        ExecutionResult result = source.graphQl().execute("{ settings { revision } }");
        assertThat(result.getErrors()).as("Version " + version).isEmpty();
        Map<String, Map<String, Object>> data = result.getData();
        return data.get("settings").get("revision");
    }
}
