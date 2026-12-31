package io.github.kpandey15.chat.conversation;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ConversationRepository extends MongoRepository<Conversation, String> {

    List<Conversation> findTop100ByUserIdOrderByUpdatedAtDesc(String userId);

    /** Always look up by owner too, so one user can never open another's conversation. */
    Optional<Conversation> findByIdAndUserId(String id, String userId);
}
