package software.sunnyday.oci.task;

import com.intellij.tasks.Comment;
import com.intellij.tasks.Task;
import com.intellij.tasks.TaskRepository;
import com.intellij.tasks.TaskType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.util.Date;

public final class OciTask extends Task {
    private final OciIssue issue;
    private final OciTaskRepository repository;

    OciTask(@NotNull OciIssue issue, @NotNull OciTaskRepository repository) {
        this.issue = issue;
        this.repository = repository;
    }

    @Override
    public @NotNull String getId() {
        return issue.id();
    }

    @Override
    public @NotNull String getSummary() {
        return issue.summaryOrId();
    }

    @Override
    public @Nullable String getDescription() {
        return issue.description();
    }

    @Override
    public Comment @NotNull [] getComments() {
        return new Comment[0];
    }

    @Override
    public @Nullable Icon getIcon() {
        return repository.getRepositoryType().getIcon();
    }

    @Override
    public @NotNull TaskType getType() {
        return TaskType.OTHER;
    }

    @Override
    public @Nullable Date getUpdated() {
        return repository.updatedDate(issue.updatedAt());
    }

    @Override
    public @Nullable Date getCreated() {
        return null;
    }

    @Override
    public boolean isClosed() {
        return issue.closed();
    }

    @Override
    public boolean isIssue() {
        return true;
    }

    @Override
    public @Nullable String getIssueUrl() {
        return issue.url();
    }

    @Override
    public @Nullable TaskRepository getRepository() {
        return repository;
    }
}
