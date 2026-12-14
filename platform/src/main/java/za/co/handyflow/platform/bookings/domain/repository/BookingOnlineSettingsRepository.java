package za.co.handyflow.platform.bookings.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.bookings.domain.model.BookingOnlineSettings;

import java.util.UUID;

public interface BookingOnlineSettingsRepository extends JpaRepository<BookingOnlineSettings, UUID> {}
