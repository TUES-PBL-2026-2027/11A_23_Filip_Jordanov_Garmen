package bg.tues.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the app against a temporary PostgreSQL database. Needs Docker. */
@SpringBootTest
@Testcontainers
class DatabaseTablesTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

    @Autowired
    StatusRepository repository;

    @Test
    void createsTablesOnStart() {
        assertThat(repository.findTables())
                .containsExactly("activities", "daily_health", "data_connections", "users");
    }
}
