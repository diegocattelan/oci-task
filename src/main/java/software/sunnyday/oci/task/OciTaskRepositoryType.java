package software.sunnyday.oci.task;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.IconLoader;
import com.intellij.tasks.config.BaseRepositoryEditor;
import com.intellij.tasks.config.TaskRepositoryEditor;
import com.intellij.tasks.TaskRepositoryType;
import com.intellij.util.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;

public final class OciTaskRepositoryType extends TaskRepositoryType<OciTaskRepository> {
    private static final Icon ICON = IconLoader.getIcon("/icons/ociTask.png", OciTaskRepositoryType.class);

    @Override
    public @NotNull String getName() {
        return "OciTask";
    }

    @Override
    public @Nullable Icon getIcon() {
        return ICON;
    }

    @Override
    public @NotNull OciTaskRepository createRepository() {
        return new OciTaskRepository(this);
    }

    @Override
    public @NotNull TaskRepositoryEditor createEditor(
            @NotNull OciTaskRepository repository,
            @NotNull Project project,
            @NotNull Consumer<? super OciTaskRepository> changeListener
    ) {
        return new BaseRepositoryEditor<>(project, repository, changeListener);
    }

    @Override
    public @NotNull Class<OciTaskRepository> getRepositoryClass() {
        return OciTaskRepository.class;
    }
}
