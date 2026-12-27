package za.co.handyflow.platform.shared;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/** The only way to an outside AI provider. It asks the company's switch, takes names and numbers of people out of the question, and writes down that it was asked. */
public interface AiGateway {

    /**
     * @param recordId the record the question is about; it goes into the log and never to the provider
     * @param people   every name, number and address of the people in it that the caller knows. They are taken out wherever they stand
     */
    record Question(String feature, String recordType, UUID recordId, String text, Collection<String> people) {}

    boolean on(TenantId tenant, String feature);

    /** @throws IllegalArgumentException for a feature that no module has declared */
    void turn(TenantId tenant, String feature, boolean on, UUID by, String byName);

    /** The answer, or empty when the provider is not set up or did not answer. An answer is a draft: a person must check it before it is used. */
    Optional<String> ask(TenantId tenant, UUID user, String userName, Question question);
}
