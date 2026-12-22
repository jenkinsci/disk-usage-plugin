package hudson.plugins.disk_usage.integration;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import hudson.model.FreeStyleBuild;
import hudson.model.FreeStyleProject;
import hudson.model.User;
import java.util.Map;
import jenkins.model.experimentalflags.UserExperimentalFlagsProperty;
import org.htmlunit.html.DomNode;
import org.htmlunit.html.HtmlElement;
import org.htmlunit.html.HtmlPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

/**
 * The disk usage of a job is a detail of the new job page, which opens a dialog with the disk usage of the builds and
 * workspaces and, unless the new build page shows it in the trends of a build, its trend, and the summary and trend of
 * the classic job page.
 */
@WithJenkins
class ProjectDiskUsageDetailTest {

    private JenkinsRule j;

    private FreeStyleProject project;

    @BeforeEach
    void setUp(JenkinsRule rule) throws Exception {
        j = rule;
        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        User.getById("classic", true);
        User.getById("alice", true)
                .addProperty(new UserExperimentalFlagsProperty(Map.of("new-job-page.flag", "true")));
        User.getById("bob", true)
                .addProperty(new UserExperimentalFlagsProperty(
                        Map.of("new-job-page.flag", "true", "new-build-page.flag", "true")));
        project = j.createFreeStyleProject("p");
        FreeStyleBuild build = j.buildAndAssertSuccess(project);
        DiskUsageTestUtil.getBuildDiskUsageAction(build).setDiskUsage(2048L);
    }

    @Test
    void newJobPageShowsDiskUsageAsDetail() throws Exception {
        HtmlPage page = jobPage("alice");

        DomNode detail = page.querySelectorAll("button.jenkins-details__item").stream()
                .filter(button -> button.getTextContent().contains("Disk usage"))
                .findFirst()
                .orElse(null);
        assertThat(detail, notNullValue());
        // the dialog renders its contents on demand
        DomNode dialog = page.querySelector(".dialog-"
                + detail.getAttributes().getNamedItem("data-dialog-id").getNodeValue() + "-template");
        assertThat(dialog, notNullValue());
        String html = page.getWebResponse().getContentAsString();
        assertThat(html, allOf(not(containsString("class=\"fileList\"")), not(containsString("diskUsage/graph/map"))));
    }

    @Test
    void dialogShowsTrend() throws Exception {
        assertThat(dialog("alice"), allOf(containsString("All builds"), containsString("diskUsage/graph/png")));
    }

    @Test
    void dialogWithNewBuildPageHasNoTrend() throws Exception {
        assertThat(dialog("bob"), allOf(containsString("All builds"), not(containsString("diskUsage/graph/png"))));
    }

    @Test
    void classicJobPageShowsSummaryAndTrend() throws Exception {
        HtmlPage page = jobPage("classic");

        String html = page.getWebResponse().getContentAsString();
        assertThat(html, allOf(containsString("class=\"fileList\""), containsString("diskUsage/graph/map")));
        assertThat(page.querySelectorAll("button.jenkins-details__item").stream()
                .anyMatch(button -> button.getTextContent().contains("Disk usage")), is(false));
    }

    /**
     * Opens the dialog of the detail and returns its contents.
     */
    private String dialog(String user) throws Exception {
        try (JenkinsRule.WebClient wc = j.createWebClient().login(user)) {
            HtmlPage page = wc.getPage(project);
            HtmlElement detail = page.querySelectorAll("button.jenkins-details__item").stream()
                    .filter(button -> button.getTextContent().contains("Disk usage"))
                    .map(HtmlElement.class::cast)
                    .findFirst()
                    .orElseThrow();
            detail.click();
            wc.waitForBackgroundJavaScript(5000);
            DomNode dialog = page.querySelector(".jenkins-dialog .disk-usage-detail");
            assertThat(dialog, notNullValue());
            return dialog.asXml();
        }
    }

    private HtmlPage jobPage(String user) throws Exception {
        try (JenkinsRule.WebClient wc = j.createWebClient().withJavaScriptEnabled(false).login(user)) {
            return wc.getPage(project);
        }
    }
}
