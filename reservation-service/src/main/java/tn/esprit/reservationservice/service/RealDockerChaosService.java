package tn.esprit.reservationservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class RealDockerChaosService {

    private final String mysqlRootPassword;

    public RealDockerChaosService(
            @Value("${MYSQL_ROOT_PASSWORD:${DB_PASSWORD:root}}") String mysqlRootPassword) {
        this.mysqlRootPassword = mysqlRootPassword;
    }

    public synchronized Restoration begin(String rawScenario) {
        String scenario = rawScenario.toUpperCase(Locale.ROOT);
        verifyDockerAvailable();

        return switch (scenario) {
            case "AVAILABILITY", "ERROR" -> beginUnavailableEvents();
            case "LATENCY", "TIMEOUT" -> beginLatency();
            case "CORRUPT", "INVALID" -> beginCorruptData();
            case "NETWORK" -> beginNetworkFailure();
            case "DB_DOWN", "DEPENDENCY" -> beginDatabaseFailure();
            default -> Restoration.noop();
        };
    }

    private Restoration beginUnavailableEvents() {
        run("docker", "stop", "events_event_service_1", "events_event_service_2");
        waitForContainerState("events_event_service_1", "exited");
        waitForContainerState("events_event_service_2", "exited");
        return () -> run("docker", "start", "events_event_service_1", "events_event_service_2");
    }

    private Restoration beginLatency() {
        run("docker", "exec", "events_event_service_1",
                "tc", "qdisc", "replace", "dev", "eth0", "root", "netem", "delay", "6000ms");
        run("docker", "exec", "events_event_service_2",
                "tc", "qdisc", "replace", "dev", "eth0", "root", "netem", "delay", "6000ms");
        return () -> {
            runAllowFailure("docker", "exec", "events_event_service_1",
                    "tc", "qdisc", "del", "dev", "eth0", "root");
            runAllowFailure("docker", "exec", "events_event_service_2",
                    "tc", "qdisc", "del", "dev", "eth0", "root");
        };
    }

    private Restoration beginCorruptData() {
        String oldCapacity = runCapture(
                "docker", "exec", "events_mysql_event",
                "mysql", "-N", "-uroot", "-p" + mysqlRootPassword,
                "-D", "event_db", "-e",
                "SELECT capacite FROM event WHERE id_event=1");

        run("docker", "exec", "events_mysql_event",
                "mysql", "-uroot", "-p" + mysqlRootPassword,
                "-D", "event_db", "-e",
                "UPDATE event SET capacite=-1 WHERE id_event=1");

        String restoredCapacity = oldCapacity == null || oldCapacity.isBlank()
                ? "0"
                : oldCapacity.trim();

        return () -> run("docker", "exec", "events_mysql_event",
                "mysql", "-uroot", "-p" + mysqlRootPassword,
                "-D", "event_db", "-e",
                "UPDATE event SET capacite=" + restoredCapacity + " WHERE id_event=1");
    }

    private Restoration beginNetworkFailure() {
        String network = runCapture(
                "docker", "inspect", "events_event_service_1",
                "--format", "{{range $name, $value := .NetworkSettings.Networks}}{{$name}}{{end}}");
        if (network == null || network.isBlank()) {
            throw new IllegalStateException("Impossible de déterminer le réseau Docker des instances Event");
        }

        String networkName = network.trim();
        run("docker", "network", "disconnect", networkName, "events_event_service_1");
        run("docker", "network", "disconnect", networkName, "events_event_service_2");

        return () -> {
            runAllowFailure("docker", "network", "connect", networkName, "events_event_service_1");
            runAllowFailure("docker", "network", "connect", networkName, "events_event_service_2");
            runAllowFailure("docker", "restart", "events_event_service_1", "events_event_service_2");
        };
    }

    private Restoration beginDatabaseFailure() {
        run("docker", "stop", "events_mysql_event");
        waitForContainerState("events_mysql_event", "exited");
        return () -> run("docker", "start", "events_mysql_event");
    }

    private void verifyDockerAvailable() {
        CommandResult result = execute(List.of("docker", "info"));
        if (result.exitCode != 0) {
            throw new IllegalStateException(
                    "Docker n'est pas accessible depuis reservation-service. "
                    + "Monte /var/run/docker.sock dans Docker Compose.");
        }
    }

    private void waitForContainerState(String containerName, String expectedState) {
        for (int i = 0; i < 20; i++) {
            String state = runCapture("docker", "inspect",
                    "--format", "{{.State.Status}}", containerName);
            if (expectedState.equalsIgnoreCase(state == null ? "" : state.trim())) {
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Attente Docker interrompue", ex);
            }
        }
    }

    private void run(String... command) {
        CommandResult result = execute(List.of(command));
        if (result.exitCode != 0) {
            throw new IllegalStateException(
                    "Commande Docker réelle en échec: " + String.join(" ", command)
                    + ". " + result.output);
        }
    }

    private void runAllowFailure(String... command) {
        CommandResult result = execute(List.of(command));
        if (result.exitCode != 0) {
            log.warn("Restauration Docker partielle pour {}: {}",
                    String.join(" ", command), result.output);
        }
    }

    private String runCapture(String... command) {
        CommandResult result = execute(List.of(command));
        if (result.exitCode != 0) {
            throw new IllegalStateException(
                    "Commande Docker réelle en échec: " + String.join(" ", command)
                    + ". " + result.output);
        }
        return result.output;
    }

    private CommandResult execute(List<String> command) {
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true);
            Process process = builder.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader =
                         new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (output.length() > 0) {
                        output.append('\n');
                    }
                    output.append(line);
                }
            }

            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new CommandResult(-1, "Timeout lors de l'exécution Docker");
            }
            return new CommandResult(process.exitValue(), output.toString().trim());
        } catch (IOException ex) {
            return new CommandResult(-1, ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new CommandResult(-1, "Commande Docker interrompue");
        }
    }

    @FunctionalInterface
    public interface Restoration {
        void restore();

        static Restoration noop() {
            return () -> {};
        }
    }

    private record CommandResult(int exitCode, String output) {
    }
}
