package software.sunnyday.oci.task;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.StartupActivity;
import com.intellij.tasks.TaskManager;
import com.intellij.tasks.TaskRepository;
import com.intellij.tasks.impl.TaskManagerImpl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

public final class OciTaskBootstrapStartupActivity implements StartupActivity.DumbAware {
    private static final Logger LOG = Logger.getInstance(OciTaskBootstrapStartupActivity.class);
    private static final String CONFIG_FILE_NAME = ".oci-task.properties";

    @Override
    public void runActivity(@NotNull Project project) {
        BootstrapConfig config = loadConfig(project);
        if (config == null || config.url() == null || config.url().isBlank()) {
            return;
        }

        TaskManager taskManager = TaskManager.getManager(project);
        if (!(taskManager instanceof TaskManagerImpl taskManagerImpl)) {
            LOG.warn("OCI Task bootstrap skipped: unsupported TaskManager implementation " + taskManager.getClass().getName());
            return;
        }

        List<TaskRepository> repositories = new ArrayList<>(Arrays.asList(taskManager.getAllRepositories()));
        boolean alreadyConfigured = repositories.stream()
                .filter(OciTaskRepository.class::isInstance)
                .map(OciTaskRepository.class::cast)
                .map(OciTaskRepository::getUrl)
                .filter(Objects::nonNull)
                .anyMatch(url -> url.equals(config.url()));

        if (alreadyConfigured) {
            LOG.info("OCI Task bootstrap skipped: repository already configured for " + config.url());
            return;
        }

        OciTaskRepository repository = new OciTaskRepository(new OciTaskRepositoryType());
        repository.setUrl(config.url());
        repository.setUsername(config.username());
        repository.setPassword(config.password());
        repository.setCommitMessageFormat("{id} {summary}");
        repositories.add(repository);
        taskManagerImpl.setRepositories(repositories);
        LOG.info("OCI Task bootstrap registered repository for " + config.url());
    }

    private static @Nullable BootstrapConfig loadConfig(@NotNull Project project) {
        Path path = findConfigPath(project);
        if (path == null) {
            return null;
        }

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
        } catch (IOException e) {
            LOG.warn("OCI Task bootstrap could not read " + path, e);
            return null;
        }

        LOG.info("OCI Task bootstrap loading configuration from " + path);
        return new BootstrapConfig(
                trimToNull(properties.getProperty("url")),
                trimToEmpty(properties.getProperty("username")),
                trimToEmpty(properties.getProperty("password"))
        );
    }

    private static @Nullable Path findConfigPath(@NotNull Project project) {
        String explicitPath = trimToNull(System.getProperty("oci.task.config"));
        if (explicitPath == null) {
            explicitPath = trimToNull(System.getenv("OCI_TASK_CONFIG"));
        }
        if (explicitPath != null) {
            Path path = Path.of(explicitPath).toAbsolutePath().normalize();
            return Files.isRegularFile(path) ? path : null;
        }

        String basePath = project.getBasePath();
        if (basePath != null) {
            Path projectConfig = Path.of(basePath, CONFIG_FILE_NAME);
            if (Files.isRegularFile(projectConfig)) {
                return projectConfig;
            }
        }

        Path workingDirectoryConfig = Path.of(System.getProperty("user.dir"), CONFIG_FILE_NAME);
        if (Files.isRegularFile(workingDirectoryConfig)) {
            return workingDirectoryConfig;
        }

        return null;
    }

    private static @Nullable String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static @NotNull String trimToEmpty(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private record BootstrapConfig(@Nullable String url, @NotNull String username, @NotNull String password) {
    }
}
