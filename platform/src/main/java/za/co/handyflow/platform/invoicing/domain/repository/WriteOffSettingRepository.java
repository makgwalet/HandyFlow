package za.co.handyflow.platform.invoicing.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.invoicing.domain.model.WriteOffSetting;

import java.util.UUID;

public interface WriteOffSettingRepository extends JpaRepository<WriteOffSetting, UUID> {}
