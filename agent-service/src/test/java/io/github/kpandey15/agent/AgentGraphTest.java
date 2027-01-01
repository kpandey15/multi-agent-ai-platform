package io.github.kpandey15.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AgentGraphTest {

    @ParameterizedTest
    @EnumSource(AgentType.class)
    void usesTheSpecialistTheRouterPicked(AgentType type) throws Exception {
        List<Turn> seenByRouter = new ArrayList<>();
        AgentGraph graph = new AgentGraph(conversation -> {
            seenByRouter.addAll(conversation);
            return type;
        });
        List<Turn> conversation = List.of(new Turn("user", "Hi"), new Turn("assistant", "Hello"), new Turn("user", "Help"));

        AgentGraph.Plan plan = graph.plan(conversation);

        assertThat(plan.agent()).isEqualTo(type.id());
        assertThat(plan.instructions()).isEqualTo(type.instructions());
        assertThat(seenByRouter).isEqualTo(conversation);
    }
}
