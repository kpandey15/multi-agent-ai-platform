package io.github.kpandey15.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ModelRouterTest {

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "coding, CODING",
        "'Writing.', WRITING",
        "'The specialist is: CODING', CODING",
        "'chat\n', CHAT",
        "'no idea', CHAT",
        "'encoding', CHAT",
        "null, CHAT"
    })
    void readsTheModelsAnswer(String answer, AgentType expected) {
        assertThat(ModelRouter.parse(answer)).isEqualTo(expected);
    }
}
