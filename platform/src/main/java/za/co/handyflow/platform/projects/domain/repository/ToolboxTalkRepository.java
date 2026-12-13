package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.ToolboxTalk;

import java.util.List;
import java.util.UUID;

public interface ToolboxTalkRepository extends JpaRepository<ToolboxTalk, UUID> {

    @Query("SELECT t FROM ToolboxTalk t WHERE t.tenantId = :tenantId AND t.projectId = :projectId ORDER BY t.talkDate DESC, t.createdAt DESC")
    List<ToolboxTalk> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);
}
