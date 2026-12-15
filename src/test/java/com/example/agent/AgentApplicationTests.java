package com.example.agent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class AgentApplicationTests {

    @Test
    void schedule(@Autowired ScheduleConfiguration scheduleConfiguration) {
        var chatClient = scheduleConfiguration.scheduleChatClient(null, null);
        var content = chatClient.prompt("fantastic. when can i pick up dog ID #45 from the shelter")
                .call()
                .content();
        IO.println(content);

    }

    @Test
    void identify(@Autowired IdentifyConfiguration identifyConfiguration) {
        var cc = identifyConfiguration.identifyChatClient(null,
                null, null);
        var result = cc.prompt("do u have any neurotic dogs?").call()
                .content();
        IO.println("result:" + result);

        var result2 = cc.prompt("tell me some fun facts about cats?").call()
                .content();
        IO.println("result: " + result2);
    }

}
