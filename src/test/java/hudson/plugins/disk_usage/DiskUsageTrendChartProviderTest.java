package hudson.plugins.disk_usage;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;

import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LineSeries;
import edu.hm.hafner.echarts.line.LinesChartModel;
import hudson.ExtensionList;
import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import java.util.List;
import jenkins.model.Jenkins;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

/**
 * The size of the builds in the trends of a build.
 */
@WithJenkins
class DiskUsageTrendChartProviderTest {

    private JenkinsRule j;

    private FreeStyleProject project;

    @BeforeEach
    void setUp(JenkinsRule rule) throws Exception {
        j = rule;
        project = j.createFreeStyleProject("p");
    }

    @Test
    void providerIsRegistered() {
        assertThat(ExtensionList.lookup(TrendChartProvider.class),
                hasItem(instanceOf(DiskUsageTrendChartProvider.class)));
    }

    @Test
    void chartOfBuildWithSize() throws Exception {
        build(1024L);
        build(2048L);
        FreeStyleBuild last = build(3072L);

        List<TrendChartDefinition> charts = new DiskUsageTrendChartProvider().createCharts(last);

        assertThat(charts, hasSize(1));
        assertThat(charts.get(0).getId(), is(DiskUsageTrendChartProvider.CHART_ID));
        assertThat(charts.get(0).createModel(new ChartModelConfiguration()), containsString("build size (KB)"));

        LinesChartModel model = DiskUsageTrendChartProvider.createModel(last, new ChartModelConfiguration());
        assertThat(model.getBuildNumbers(), contains(1, 2, 3));
        assertThat(model.getSeries(), hasSize(1));
        LineSeries series = model.getSeries().get(0);
        assertThat(series.getName(), is("build size (KB)"));
        assertThat(series.getData(), contains(1.0, 2.0, 3.0));
    }

    @Test
    void chartEndsAtTheBuild() throws Exception {
        build(1024L);
        FreeStyleBuild second = build(2048L);
        build(3072L);

        LinesChartModel model = DiskUsageTrendChartProvider.createModel(second, new ChartModelConfiguration());

        assertThat(model.getBuildNumbers(), contains(1, 2));
    }

    @Test
    void noChartWithoutSize() throws Exception {
        assertThat(new DiskUsageTrendChartProvider().createCharts(build(0L)), is(empty()));
    }

    @Test
    void noChartWithoutGraphs() throws Exception {
        FreeStyleBuild build = build(1024L);
        Jenkins.get().getPlugin(DiskUsagePlugin.class).getConfiguration().setShowGraph(false);

        assertThat(new DiskUsageTrendChartProvider().createCharts(build), is(empty()));
    }

    private FreeStyleBuild build(long size) throws Exception {
        FreeStyleBuild build = j.buildAndAssertSuccess(project);
        build.getAction(BuildDiskUsageAction.class).setDiskUsage(size);
        return build;
    }
}
