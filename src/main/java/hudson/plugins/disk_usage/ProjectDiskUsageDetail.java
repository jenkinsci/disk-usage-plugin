package hudson.plugins.disk_usage;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.model.Job;
import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import jenkins.model.details.Detail;
import jenkins.model.details.DetailFactory;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;

/**
 * The disk usage of a job in the details of the new job page, opening a dialog with the disk usage of the builds and
 * workspaces and, unless the new build page shows it in the trends of a build (see
 * {@link DiskUsageTrendChartProvider}), its trend. The classic job page shows them in the {@code jobMain.jelly} and
 * {@code floatingBox.jelly} of the {@link ProjectDiskUsageAction}.
 */
@Restricted(NoExternalUse.class)
public class ProjectDiskUsageDetail extends Detail {

    private static final Logger LOGGER = Logger.getLogger(ProjectDiskUsageDetail.class.getName());

    private final ProjectDiskUsageAction action;

    ProjectDiskUsageDetail(Job<?, ?> job, ProjectDiskUsageAction action) {
        super(job);
        this.action = action;
    }

    public ProjectDiskUsageAction getAction() {
        return action;
    }

    @Override
    public String getIconClassName() {
        return "symbol-disk-usage plugin-disk-usage";
    }

    @Override
    public String getDisplayName() {
        return Messages.ProjectDiskUsageDetail_DisplayName(action.getSizeInString(action.getJobRootDirDiskUsage()));
    }

    /**
     * Whether the job uses disk space, the condition of the classic job page to show the disk usage.
     */
    static boolean hasDiskUsage(ProjectDiskUsageAction action) {
        try {
            return action.getAllDiskUsageWorkspace() > 0
                    || action.getJobRootDirDiskUsage() > 0
                    || action.getAllBuildsDiskUsage() > 0;
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Failed to read the disk usage of the builds", e);
            return false;
        }
    }

    @Extension
    public static final class Factory extends DetailFactory<Job> {
        @Override
        public Class<Job> type() {
            return Job.class;
        }

        @NonNull
        @Override
        public List<? extends Detail> createFor(@NonNull Job target) {
            Job<?, ?> job = target;
            ProjectDiskUsageAction action = job.getAction(ProjectDiskUsageAction.class);
            if (action == null || !hasDiskUsage(action)) {
                return List.of();
            }
            return List.of(new ProjectDiskUsageDetail(job, action));
        }
    }
}
