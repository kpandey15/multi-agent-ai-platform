package io.github.kpandey15.agent;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.state.AgentState;
import org.springframework.stereotype.Component;

/**
 * The workflow: START -> router -> one specialist -> END.
 *
 * <p>The graph decides who answers and with which instructions. The answer itself is generated afterwards, so that
 * it can be streamed to the user word by word. Steps such as web search belong here, as nodes before a specialist.
 */
@Component
public class AgentGraph {

    private static final String ROUTER = "router";

    private final CompiledGraph<State> graph;

    public AgentGraph(Router router) throws GraphStateException {
        StateGraph<State> builder = new StateGraph<>(State::new);
        builder.addNode(ROUTER, node_async(state -> Map.of(State.AGENT, router.route(state.conversation()).id())));
        builder.addEdge(START, ROUTER);

        Map<String, String> specialists = new HashMap<>();
        for (AgentType type : AgentType.values()) {
            builder.addNode(type.id(), node_async(state -> Map.of(State.INSTRUCTIONS, type.instructions())));
            builder.addEdge(type.id(), END);
            specialists.put(type.id(), type.id());
        }
        builder.addConditionalEdges(ROUTER, edge_async(State::agent), specialists);
        this.graph = builder.compile();
    }

    /** Blocks while the router model runs. */
    public Plan plan(List<Turn> conversation) {
        // Plain maps, because the graph may serialize its state between steps.
        List<Map<String, String>> turns = conversation.stream()
                .map(turn -> Map.of("role", turn.role(), "content", turn.content()))
                .toList();
        State result = graph.invoke(Map.of(State.CONVERSATION, turns))
                .orElseThrow(() -> new IllegalStateException("The agent graph produced no result"));
        return new Plan(result.agent(), result.instructions());
    }

    public record Plan(String agent, String instructions) {
    }

    static final class State extends AgentState {

        static final String CONVERSATION = "conversation";
        static final String AGENT = "agent";
        static final String INSTRUCTIONS = "instructions";

        State(Map<String, Object> data) {
            super(data);
        }

        List<Turn> conversation() {
            List<Map<String, String>> turns = this.<List<Map<String, String>>>value(CONVERSATION).orElseThrow();
            return turns.stream().map(turn -> new Turn(turn.get("role"), turn.get("content"))).toList();
        }

        String agent() {
            return this.<String>value(AGENT).orElseThrow();
        }

        String instructions() {
            return this.<String>value(INSTRUCTIONS).orElseThrow();
        }
    }
}
