import io.github.cdimascio.dotenv.Dotenv;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SecurityConfig {

    /**
     * Disable Spring Security auto-configuration.
     *
     * We added spring-boot-starter-security only for the AES encryption utilities.
     * This application is not a web app and does not need Spring Security's
     * authentication/authorization filters.
     */
    // No beans needed - Spring Security will auto-configure with default settings.
    // For a CLI app this is fine. If you later add web endpoints,
    // configure SecurityFilterChain beans here.
}