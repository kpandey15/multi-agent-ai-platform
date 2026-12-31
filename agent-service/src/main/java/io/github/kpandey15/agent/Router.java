package io.github.kpandey15.agent;

import java.util.List;

/** Decides which specialist should answer. */
public interface Router {

    AgentType route(List<Turn> conversation);
}
