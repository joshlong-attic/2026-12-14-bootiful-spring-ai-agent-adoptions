package com.example.agent;

import org.a2aproject.sdk.spec.*;
import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.a2a.server.AgentExecutorAdapter;
import org.springframework.ai.agent.a2a.server.ConvertingAgent;
import org.springframework.ai.agent.chatclient.ChatClientAgent;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.FileCheckpointStore;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.annotation.Id;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.io.File;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

@SpringBootApplication
public class AgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }
}


record DogAdoptionSuggestion(Integer id, String reply) {
}

record ScheduledAdoption(int dogId, Instant scheduledTime) {
}

interface DogRepository extends ListCrudRepository<Dog, Integer> {
}

record Dog(@Id int id, String name, String description) {
}


@Configuration
class IdentifyConfiguration {

    @Bean
    ToolCallback skillsTool() {
        return SkillsTool.builder()
                .addSkillsResource(new ClassPathResource("/META-INF/skills"))
                .build();
    }

    @Bean
    QuestionAnswerAdvisor questionAnswerAdvisor(DogRepository repository,
                                                VectorStore vectorStore) {
        if (false)
            repository.findAll().forEach(dog -> {
                var dogument = new Document("id: %s, name: %s, description: %s".formatted(
                        dog.id(), dog.name(), dog.description()
                ));
                vectorStore.add(List.of(dogument));
            });


        return QuestionAnswerAdvisor.builder(vectorStore)
                .promptTemplate(new PromptTemplate(
                        """
                                {query}
                                
                                Context information is below, surrounded by ---------------------
                                
                                ---------------------
                                {question_answer_context}
                                ---------------------
                                
                                Given the context and provided history information and not prior knowledge,
                                reply to the user comment. If the answer is not in the context, consult the 
                                skills or other sources in the context, if possible. 
                                """
                ))
                .build();
    }

    @Bean
    ChatClientAgent<String, DogAdoptionSuggestion> identifyChatClientAgent() {
        return ChatClientAgent
                .builder(identifyChatClient(null, null, null))
                .outputType(DogAdoptionSuggestion.class)
                .build();
    }

    @Bean
    ChatClient identifyChatClient(ToolCallback skillsTool,
                                  QuestionAnswerAdvisor q,
                                  ChatClient.Builder builder) {
        return builder.clone()
                .defaultAdvisors(q)
                .defaultTools(skillsTool)
                .defaultSystem("""
                        you're an ai powered assistant to help people adopt a dog from a Pooch Palace location.
                        
                        if the user asks about a dog, try to find it in the database. if you can't find it, ask the user to provide more information. 
                        return -1 and a question urging the user to provide more information. 
                        """)
                .build();
    }
}

@Configuration
class ScheduleConfiguration {

    @Bean
    ChatClientAgent<String, ScheduledAdoption> scheduledAdoptionChatClientAgent() {
        return ChatClientAgent
                .builder(scheduleChatClient(null, null))
                .outputType(ScheduledAdoption.class)
                .build();
    }

    @Bean
    ChatClient scheduleChatClient(Scheduler scheduler, ChatClient.Builder builder) {
        return builder.clone()
                .defaultTools(scheduler)
                .build();
    }
}

@Service
class Scheduler {

    @Tool(description = "schedule an appoitnment to pikc up or adopt a dog from a Pooch Palace location")
    Instant schedule(int dogId) {
        var i = Instant.now().plus(3, ChronoUnit.DAYS);
        IO.println("scheduling " + i + "for " + dogId);
        return i;
    }
}

@Configuration
class A2aConfiguration {

    @Bean
    AgentCard agentCard() {
        var url = "http://localhost:8080";
        var skill = AgentSkill
                .builder()
                .id("adoptions")
                .description("adoptions")
                .name("poochpalace")
                .tags(List.of("adoptions", "dogs", "cats"))
                .build();
        return AgentCard
                .builder()
                .capabilities(AgentCapabilities.builder().pushNotifications(false).streaming(false).build())
                .version("0.0.1")
                .skills(List.of(skill))
                .url(url)
                .provider(new AgentProvider("pooch palace",url))
                .defaultInputModes(List.of(MediaType.TEXT_PLAIN_VALUE))
                .defaultOutputModes(List.of(MediaType.APPLICATION_JSON_VALUE))
                .supportedInterfaces(List.of(new AgentInterface("JSONRPC", url)))
                .description("Pooch Palace shelter adoption agent")
                .name("Pooch Palace")
                .build();
    }

    @Bean
    Agent<List<Part<?>>, List<Artifact>> a2aAgent(Graph<String, ScheduledAdoption> graph) {
        var graphAgent = GraphAgent
                .builder(graph)
                .build();
        return ConvertingAgent
                .builder(graphAgent)
                .enable(new CheckpointFeature(new FileCheckpointStore(new File("checkpoint"))))
                .build();
    }

    @Bean
    AgentExecutorAdapter agentExecutorAdapter() {
        return new AgentExecutorAdapter(a2aAgent(null));
    }

}

@Controller
@ResponseBody
class AdoptionsAgentController {

    private final GraphAgent<String, ScheduledAdoption> graphAgent;

    AdoptionsAgentController(Graph<String, ScheduledAdoption> graph) {
        this.graphAgent = GraphAgent
                .builder(graph)
                .enable(new CheckpointFeature(new FileCheckpointStore(new File("checkpoint"))))
                .build();
    }

    @GetMapping("/adoptions/{id}/answer")
    Map<String, Object> adopt(@PathVariable String id,
                              @RequestParam String answer) throws Exception {
        var runId = new RunIdentification(id, id);
        try {
            var output = this.graphAgent.resumeResult(runId, answer).output();
            /*
            var run = this.graphAgent.run(application, runId);
            try (var events = run.events();) {
                while (events.receiveNext()) {

                    var next = (AgentEvent) events.next();
                    var message = switch (next) {
                        case AgentLifecycleEvent.AgentResumedEvent  e -> e.message();
                        default -> null;
                    } ;
                }
            }*/
            return Map.of("application", output, "id", id);
        } //
        catch (InteractionRequiredException ire) {
            return Map.of("id", id, "question", ire.getPayload());
        }
    }

    @GetMapping("/adoptions")
    Map<String, Object> adopt(@RequestParam String application) throws Exception {
        var id = UUID.randomUUID().toString();
        var runId = new RunIdentification(id, id);
        try {
            var output = this.graphAgent.result(application, runId).output();
    /*
            var run = this.graphAgent.run(application, runId);
            try (var events = run.events();) {
                while (events.receiveNext()) {

                    var next = (AgentEvent) events.next();
                    var message = switch (next) {
                        case AgentLifecycleEvent.AgentResumedEvent  e -> e.message();
                        default -> null;
                    } ;
                }
            }*/
            return Map.of("application", output, "id", id);
        } //
        catch (InteractionRequiredException ire) {
            return Map.of("id", id, "question", ire.getPayload());
        }
    }

}


@Configuration
class GraphConfiguration {

    //    @Bean
    Agent<String, ScheduledAdoption> agent(Graph<String, ScheduledAdoption> adoptionGraphAgent) {
        return GraphAgent.builder(adoptionGraphAgent).build();
    }

    @Bean
    Graph<String, ScheduledAdoption> findDogOfDreams(
            DogRepository repository,
            ScheduleConfiguration scheduleConfiguration,
            IdentifyConfiguration identifyConfiguration) {

        // start -> identify -> (refine -> identify) -> schedule -> end
        var identifyNode = AgentNodes.subAgent("identify", identifyConfiguration.identifyChatClientAgent());
        var scheduleNode = AgentNodes.subAgent("schedule", scheduleConfiguration.scheduledAdoptionChatClientAgent());
        var refine = AgentNodes.interrupt("refine", DogAdoptionSuggestion.class, String.class, DogAdoptionSuggestion::reply);
        var found = (Predicate<DogAdoptionSuggestion>) dogAdoptionSuggestion -> {
            var foundResult = dogAdoptionSuggestion.id() != null && repository.existsById(dogAdoptionSuggestion.id());
            IO.println("found? " + foundResult);
            return foundResult;
        };
        return Graph
                .builder()
                .inputType(String.class)
                .outputType(ScheduledAdoption.class)
                .build(g -> g
                        .edge(g.start, identifyNode)
                        .conditionalEdge(identifyNode, refine, found.negate())
                        .edge(refine, identifyNode)
                        .edge(identifyNode, scheduleNode, found, dogAdoptionSuggestion -> "schedule " +
                                dogAdoptionSuggestion.id() + " for pickup")
                        .edge(scheduleNode, g.end));
    }
}


// start
// identify -> refine
// refine -> identify
// scheduling
// end