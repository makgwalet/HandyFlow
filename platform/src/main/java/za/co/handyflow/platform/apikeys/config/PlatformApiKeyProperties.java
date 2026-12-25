package za.co.handyflow.platform.apikeys.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings for platform API key authentication (patch 1007). Everything is off or empty by default.
 * <ul>
 *   <li>{@code enabled}: false means a key is never accepted, whatever it is. Switch on only after reading docs/platform/PLATFORM_API_KEYS.md.</li>
 *   <li>{@code environment}: LIVE or TEST. Only keys of this environment are accepted by this server.</li>
 *   <li>{@code routes}: per integration, the only endpoints it may call, written as "METHOD /api/v1/path" (a "*" is one path part, "**" at the end is the rest).
 *       An integration with no routes can call nothing. Endpoints in the areas no key may reach are ignored.</li>
 * </ul>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "handyflow.api-keys")
public class PlatformApiKeyProperties {
    private boolean enabled = false;
    private String environment = "LIVE";
    private Map<String, List<String>> routes = new HashMap<>();
}
