package hudson.plugins.disk_usage;

import edu.hm.hafner.echarts.Build;
import edu.hm.hafner.echarts.BuildResult;
import edu.hm.hafner.echarts.ChartModelConfiguration;
import edu.hm.hafner.echarts.line.LineSeries;
import edu.hm.hafner.echarts.line.LinesChartModel;
import edu.hm.hafner.echarts.line.LinesDataSet;
import edu.hm.hafner.echarts.line.SeriesBuilder;
import hudson.model.AbstractBuild;
import hudson.model.Run;
import io.jenkins.plugins.echarts.JenkinsPalette;
import io.jenkins.plugins.metrics.model.TrendChartDefinition;
import io.jenkins.plugins.metrics.model.TrendChartProvider;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.variant.OptionalExtension;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;

/**
 * The size of the builds of a job, up to a build, in the trends of the build. The plugin records the size of each
 * build; the sizes of the job directory and the workspaces are recorded for the job only, so they have no trend.
 */
@Restricted(NoExternalUse.class)
@OptionalExtension(requirePlugins = "metrics-aggregation")
public class DiskUsageTrendChartProvider extends TrendChartProvider {

    static final String ID = "disk-usage";
    static final String CHART_ID = "builds";
    private static final String SIZE = "size";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayName() {
        return Messages.displayName();
    }

    @Override
    public List<TrendChartDefinition> createCharts(Run<?, ?> run) {
        DiskUsageProperty property = getProperty(run);
        DiskUsagePlugin plugin = Jenkins.get().getPlugin(DiskUsagePlugin.class);
        if (property == null || plugin == null || !plugin.getConfiguration().isShowGraph()
                || property.getDiskUsageOfBuild(run.getNumber()) <= 0) {
            return List.of();
        }
        return List.of(new TrendChartDefinition(
                CHART_ID,
                Messages.DiskUsageTrendChartProvider_BuildSize(),
                configuration -> createModel(run, configuration)));
    }

    private static DiskUsageProperty getProperty(Run<?, ?> run) {
        if (run instanceof AbstractBuild<?, ?> build) {
            return build.getProject().getProperty(DiskUsageProperty.class);
        }
        return null;
    }

    /**
     * The size of the builds up to the specified build, in the unit of the largest build.
     */
    static LinesChartModel createModel(Run<?, ?> run, ChartModelConfiguration configuration) {
        DiskUsageProperty property = getProperty(run);
        List<BuildResult<Long>> history = property == null ? List.of() : property.getDiskUsageOfBuilds().stream()
                .filter(information -> information.getNumber() <= run.getNumber() && information.getSize() > 0)
                .sorted(Comparator.comparingInt(DiskUsageBuildInformation::getNumber).reversed())
                .map(information -> new BuildResult<>(
                        new Build(information.getNumber(), "#" + information.getNumber(),
                                (int) (information.getTimestamp() / 1000)),
                        information.getSize()))
                .toList();
        SeriesBuilder<Long> builder = new SeriesBuilder<>() {
            @Override
            protected Map<String, Double> computeSeries(Long size) {
                Map<String, Double> series = new HashMap<>();
                series.put(SIZE, size.doubleValue());
                return series;
            }
        };
        LinesDataSet dataSet = builder.createDataSet(configuration, history);
        LinesChartModel model = new LinesChartModel(dataSet);
        model.useContinuousRangeAxis();

        List<Double> sizes = dataSet.containsSeries(SIZE) ? dataSet.getSeries(SIZE) : List.of();
        long max = sizes.stream().mapToLong(Double::longValue).max().orElse(0);
        int floor = Math.min((int) DiskUsageUtil.getScale(max), 4);
        double base = Math.pow(1024, floor);
        LineSeries series = new LineSeries(
                Messages.DiskUsageTrendChartProvider_Size(DiskUsageUtil.getUnitString(floor)),
                JenkinsPalette.BLUE.normal(),
                LineSeries.StackedMode.SEPARATE_LINES,
                LineSeries.FilledMode.FILLED);
        series.addAll(sizes.stream().map(size -> Math.round(size / base * 100) / 100.0).toList());
        model.addSeries(series);
        return model;
    }
}
