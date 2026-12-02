package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreFreelancerDocument;

import java.util.List;
import java.util.UUID;

public interface CreFreelancerDocumentRepository extends JpaRepository<CreFreelancerDocument, UUID> {
    List<CreFreelancerDocument> findByFreelancerIdOrderByUploadedAtAsc(UUID freelancerId);
}
