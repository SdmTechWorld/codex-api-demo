package com.sdmtechworld.ticketmanager.ticket;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import com.sdmtechworld.ticketmanager.user.Role;
import com.sdmtechworld.ticketmanager.user.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.profiles.active=default")
class TicketDtoTest {
    @Autowired
    private JsonMapper json;
    @Autowired
    private Validator validator;

    @Test
    void trimsTextAndDefaultsOmittedPriority() {
        String body = """
                {"title":" Login ","description":"  First\\nSecond  "}
                """;
        var create = json.readValue(body, CreateTicketRequest.class);
        assertThat(create).isEqualTo(new CreateTicketRequest("Login", "First\nSecond", Priority.MEDIUM));
        assertThat(json.readValue(body, UpdateTicketRequest.class))
                .isEqualTo(new UpdateTicketRequest("Login", "First\nSecond"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LOW", "MEDIUM", "HIGH", "CRITICAL"})
    void acceptsEachPriority(String value) {
        var body = """
                {"title":"T","description":"D","priority":"%s"}
                """.formatted(value);
        assertThat(json.readValue(body, CreateTicketRequest.class).priority().name()).isEqualTo(value);
        assertThatThrownBy(() -> json.readValue(body, UpdateTicketRequest.class))
                .isInstanceOf(JacksonException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "0", "\"1\"", "\"high\"", "\"URGENT\"", "\"\""})
    void rejectsInvalidPriority(String value) {
        String body = """
                {"title":"T","description":"D","priority":%s}
                """.formatted(value);
        assertThatThrownBy(() -> json.readValue(body, CreateTicketRequest.class))
                .isInstanceOf(JacksonException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"createdBy", "assignedTo", "id", "status", "updatedAt", "createdAt"})
    void rejectsServerManagedFields(String field) {
        String body = """
                {"title":"T","description":"D","%s":null}
                """.formatted(field);
        assertThatThrownBy(() -> json.readValue(body, CreateTicketRequest.class)).isInstanceOf(JacksonException.class);
        assertThatThrownBy(() -> json.readValue(body, UpdateTicketRequest.class)).isInstanceOf(JacksonException.class);
    }

    @Test
    void validatesBothRequestsInUnicodeCodePointsAfterTrimming() {
        String title = "😀".repeat(150);
        String description = "😀".repeat(5000);
        check(" " + title, description + " ", true);
        check("a", "b", true);
        check(title + "a", description, false);
        check(title, description + "a", false);
        check(null, description, false);
        check(title, null, false);
        check(" \t ", description, false);
        check(title, "\n", false);
        check("a\0b", description, false);
    }

    private void check(String title, String description, boolean valid) {
        assertThat(validator.validate(new CreateTicketRequest(title, description, null)).isEmpty()).isEqualTo(valid);
        assertThat(validator.validate(new UpdateTicketRequest(title, description)).isEmpty()).isEqualTo(valid);
    }

    @Test
    void serializesPublicFieldsAndUsesIdsForUsers() {
        var owner = new User("Sam", "sam@example.org", "hash", Role.CUSTOMER);
        var agent = new User("Lee", "lee@example.org", "hash", Role.AGENT);
        ReflectionTestUtils.setField(owner, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(agent, "id", UUID.randomUUID());
        var ticket = new Ticket("Login", "Timeout", owner, Priority.HIGH);
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(ticket, "createdAt", Instant.EPOCH);
        ReflectionTestUtils.setField(ticket, "updatedAt", Instant.EPOCH.plusSeconds(30));
        var body = json.valueToTree(TicketResponse.from(ticket));
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "title", "description", "status",
                "priority", "createdBy", "assignedTo", "createdAt", "updatedAt");
        assertThat(body.get("createdBy").asString()).isEqualTo(owner.getId().toString());
        assertThat(body.get("assignedTo").isNull()).isTrue();
        assertThat(body.get("createdAt").asString()).isEqualTo("1970-01-01T00:00:00Z");
        assertThat(body.get("updatedAt").asString()).isEqualTo("1970-01-01T00:00:30Z");
        ticket.assignTo(agent);
        assertThat(TicketResponse.from(ticket).assignedTo()).isEqualTo(agent.getId());
    }
}
