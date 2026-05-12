package software.sunnyday.oci.task;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.tasks.LocalTask;
import com.intellij.tasks.Task;
import com.intellij.tasks.TaskRepositoryType;
import com.intellij.tasks.impl.BaseRepository;
import com.intellij.util.xmlb.annotations.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Date;
import java.util.List;

@Tag("OciTask")
public final class OciTaskRepository extends BaseRepository {
    private static final Logger LOG = Logger.getInstance(OciTaskRepository.class);

    @SuppressWarnings("unused")
    public OciTaskRepository() {
    }

    public OciTaskRepository(@NotNull TaskRepositoryType<?> type) {
        super(type);
    }

    private OciTaskRepository(@NotNull OciTaskRepository other) {
        super(other);
    }

    @Override
    public @NotNull OciTaskRepository clone() {
        return new OciTaskRepository(this);
    }

    @Override
    public @NotNull String getPresentableName() {
        return "OCI Task";
    }

    @Override
    public boolean isConfigured() {
        return getUrl() != null && !getUrl().isBlank();
    }

    @Override
    protected int getFeatures() {
        return NATIVE_SEARCH | BASIC_HTTP_AUTHORIZATION | TIME_MANAGEMENT;
    }

    @Override
    public @NotNull Task[] getIssues(@Nullable String query, int offset, int limit, boolean withClosed) throws Exception {
        return getIssues(query, offset, limit, withClosed, null);
    }

    @Override
    public @NotNull Task[] getIssues(
            @Nullable String query,
            int offset,
            int limit,
            boolean withClosed,
            @Nullable ProgressIndicator cancelled
    ) throws Exception {
        LOG.info("OCI Task getIssues: query=" + query + ", offset=" + offset + ", limit=" + limit + ", withClosed=" + withClosed);
        List<OciIssue> issues = client().search(query, offset, limit, withClosed);
        LOG.info("OCI Task getIssues result count=" + issues.size());
        return issues.stream()
                .map(issue -> new OciTask(issue, this))
                .toArray(Task[]::new);
    }

    @Override
    public @NotNull Task[] getIssues(@Nullable String query, int max, long since) throws Exception {
        LOG.info("OCI Task getIssues since: query=" + query + ", max=" + max + ", since=" + since);
        List<OciIssue> issues = client().searchUpdatedSince(query, max, since);
        LOG.info("OCI Task getIssues since result count=" + issues.size());
        return issues.stream()
                .map(issue -> new OciTask(issue, this))
                .toArray(Task[]::new);
    }

    @Override
    public @Nullable Task findTask(@NotNull String id) throws Exception {
        LOG.info("OCI Task findTask: id=" + id);
        OciIssue issue = client().find(id);
        LOG.info("OCI Task findTask result=" + (issue == null ? "null" : issue.id()));
        return issue == null ? null : new OciTask(issue, this);
    }

    @Override
    public void updateTimeSpent(@NotNull LocalTask task, @NotNull String timeSpent, @NotNull String comment) throws Exception {
        LOG.info("OCI Task updateTimeSpent: task=" + task.getId() + ", timeSpent=" + timeSpent);
        client().saveTime(task.getId(), timeSpent, comment);
    }

    private OciTaskClient client() {
        return new OciTaskClient(getUrl(), getUsername(), getPassword());
    }

    Date updatedDate(long epochMillis) {
        return epochMillis <= 0 ? null : new Date(epochMillis);
    }
}
