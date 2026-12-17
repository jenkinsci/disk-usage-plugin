/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package hudson.plugins.disk_usage;

import com.google.common.collect.Maps;
import edu.umd.cs.findbugs.annotations.NonNull;
import edu.umd.cs.findbugs.annotations.Nullable;
import hudson.BulkChange;
import hudson.FilePath;
import hudson.XmlFile;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.Job;
import hudson.model.Node;
import hudson.model.Run;
import hudson.model.Saveable;
import hudson.model.listeners.SaveableListener;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.logging.Level;
import java.util.logging.Logger;
import jenkins.model.Jenkins;
import org.apache.commons.io.FileUtils;

/**
 *
 * @author Lucie Votypkova
 */
public class ProjectDiskUsage implements Saveable {

    protected transient Job job;
    protected Long diskUsageWithoutBuilds = 0L;
    protected Map<String, Map<String, Long>> slaveWorkspacesUsage = new ConcurrentHashMap<>();
    private Set<DiskUsageBuildInformation> buildDiskUsage = new CopyOnWriteArraySet<>();
    private boolean allBuildsLoaded;


    @Deprecated(forRemoval = true)
    public Map<String, Map<String, Long>> getSlaveWorkspacesUsage() {
        return getAgentWorkspacesUsage();
    }

    public Map<String, Map<String, Long>> getAgentWorkspacesUsage() {
        return Maps.newHashMap(slaveWorkspacesUsage);
    }

    public XmlFile getConfigFile() {
        return new XmlFile(new File(job.getRootDir(), "disk-usage.xml"));
    }

    public void setProject(Job job) {
        this.job = job;
    }

    public boolean isBuildsLoaded() {
        return buildDiskUsage != null;
    }

    public Set<DiskUsageBuildInformation> getBuildDiskUsage(boolean needAll) {
        Set<DiskUsageBuildInformation> information = new HashSet<>();
        if(needAll && !allBuildsLoaded) {
            try {
                loadAllBuilds();
            }
            catch (Exception e) {
                Logger.getLogger(getClass().getName()).log(Level.WARNING, "Failed to load builds " + getConfigFile(), e);
            }
        }
        information.addAll(buildDiskUsage);
        return information;
    }

    public synchronized void save() {
        if(BulkChange.contains(this)) {
            return;
        }
        try {
            getConfigFile().write(this);
            SaveableListener.fireOnChange(this, getConfigFile());
        } catch (IOException e) {
            Logger.getLogger(getClass().getName()).log(Level.WARNING, "Failed to save " + getConfigFile(), e);
        }

    }

    public void removeBuild(DiskUsageBuildInformation information) {
        buildDiskUsage.remove(information);
    }

    private int numberOfBuildFolders() throws IOException {
        File file = job.getBuildDir();
        int count = 0;
        if(file != null && file.exists() && file.isDirectory()) {
            File[] files = file.listFiles();
            if (files == null) {
                return count;
            }
            for(File f: files) {
                // builds are directories named by their number
                if(f.isDirectory() && !FileUtils.isSymlink(f) && f.getName().matches("[0-9]+")) {
                    count++;
                }
            }
        }
        return count;
    }

    @Deprecated(forRemoval = true)
    public void putSlaveWorkspaceSize(Node node, String path, Long size) {
        putAgentWorkspaceSize(node, path, size);
    }

    public void putAgentWorkspaceSize(@NonNull Node node, String path, Long size) {
        Map<String, Long> workspacesInfo = slaveWorkspacesUsage.get(node.getNodeName());
        if(workspacesInfo == null) {
            workspacesInfo = new ConcurrentHashMap<>();
        }
        // worksace with 0 are only initiative (are not counted yet) or does not exists
        // no nexist workspaces are removed in method checkWorkspaces in class DiskUsageProperty
        if(workspacesInfo.get(path) == null || size > 0l) {
            workspacesInfo.put(path, size);
        }
        slaveWorkspacesUsage.put(node.getNodeName(), workspacesInfo);
    }

    public boolean containsBuildWithId(String id) {
        for(DiskUsageBuildInformation inf: buildDiskUsage) {
            if(inf.getId().equals(id)) {
                return true;
            }
        }
        return false;
    }

    public void loadAllBuilds() throws IOException {
        load();
        int loadedBuildInformation = buildDiskUsage.size();
        if(loadedBuildInformation >= numberOfBuildFolders()) {
            return;
        }
        AbstractProject project = (AbstractProject) job;
        List<Run> list = project.getBuilds();
        buildDiskUsage = new CopyOnWriteArraySet<>();
        for(Run run: list) {
            if(run instanceof AbstractBuild) {
                if(containsBuildWithId(run.getId())) {
                    continue;
                }
                AbstractBuild build = (AbstractBuild) run;
                FilePath workspace = build.getWorkspace();
                Node node = build.getBuiltOn();
                if(workspace != null && node != null) {
                    putAgentWorkspaceSize(node, workspace.getRemote(), 0l);
                }
                DiskUsageBuildInformation information = new DiskUsageBuildInformation(build.getId(), build.getTimeInMillis(), build.number, 0l);
                addBuildInformation(information, build);
            }
        }
        allBuildsLoaded = true;
        DiskUsageProperty property = (DiskUsageProperty) job.getProperty(DiskUsageProperty.class);
        property.checkWorkspaces(true);
        save();
    }

    public synchronized void load() {
        XmlFile file = getConfigFile();
        if(!file.getFile().exists()) {
            return;
        }
        try {
            file.unmarshal(this);
        } catch (IOException e) {
            Logger.getLogger(getClass().getName()).log(Level.WARNING, "Failed to load " + file, e);
        }
    }

    public DiskUsageBuildInformation getDiskUsageBuildInformation(int number) {
        for(DiskUsageBuildInformation information: buildDiskUsage) {
            if(information.getNumber() == number) {
                return information;
            }
        }
        return null;
    }

    public void addBuildInformation(DiskUsageBuildInformation info, @Nullable AbstractBuild build) {
        if(!containsBuildWithId(info.getId())) {
            buildDiskUsage.add(info);
            if (build == null) {
                return;
            }
            FilePath workspace = build.getWorkspace();
            Node node = build.getBuiltOn();
            if(workspace != null && node != null) {
                putAgentWorkspaceSize(node, workspace.getRemote(), 0l);
            }
        }
    }

    private void removeDeletedBuilds() {

        Iterator<DiskUsageBuildInformation> iterator = buildDiskUsage.iterator();
        while(iterator.hasNext()) {
            DiskUsageBuildInformation information = iterator.next();
            File buildDir = new File(Jenkins.get().getBuildDirFor(job), information.getId());
            if(!buildDir.exists()) {
                buildDiskUsage.remove(information);
            }
        }
    }
}
