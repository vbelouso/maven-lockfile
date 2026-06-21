package io.github.chains_project.maven_lockfile.quarkus;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;

class QuarkusProjectDetectorTest {

    private final QuarkusProjectDetector detector = new QuarkusProjectDetector();

    @Test
    void detectsAppliedQuarkusMavenPlugin() {
        MavenProject project = projectWithBuildPlugin("io.quarkus", "quarkus-maven-plugin");
        assertThat(detector.isQuarkusProject(project)).isTrue();
    }

    @Test
    void ignoresNonQuarkusProject() {
        MavenProject project = projectWithBuildPlugin("org.springframework.boot", "spring-boot-maven-plugin");
        assertThat(detector.isQuarkusProject(project)).isFalse();
    }

    @Test
    void ignoresProjectWithNoBuildPlugins() {
        MavenProject project = new MavenProject(new Model());
        assertThat(detector.isQuarkusProject(project)).isFalse();
    }

    @Test
    void ignoresNullProject() {
        assertThat(detector.isQuarkusProject(null)).isFalse();
    }

    @Test
    void ignoresWrongArtifactId() {
        MavenProject project = projectWithBuildPlugin("io.quarkus", "quarkus-extension-plugin");
        assertThat(detector.isQuarkusProject(project)).isFalse();
    }

    @Test
    void ignoresWrongGroupId() {
        MavenProject project = projectWithBuildPlugin("com.example", "quarkus-maven-plugin");
        assertThat(detector.isQuarkusProject(project)).isFalse();
    }

    @Test
    void detectsQuarkusPlatformGroupId() {
        // Projects using ${quarkus.platform.group-id} resolve to io.quarkus.platform
        MavenProject project = projectWithBuildPlugin("io.quarkus.platform", "quarkus-maven-plugin");
        assertThat(detector.isQuarkusProject(project)).isTrue();
    }

    @Test
    void detectsWhenMultiplePluginsPresent() {
        Plugin other = plugin("org.apache.maven.plugins", "maven-compiler-plugin");
        Plugin quarkus = plugin("io.quarkus", "quarkus-maven-plugin");
        MavenProject project = projectWithBuildPlugins(Arrays.asList(other, quarkus));
        assertThat(detector.isQuarkusProject(project)).isTrue();
    }

    private static MavenProject projectWithBuildPlugin(String groupId, String artifactId) {
        return projectWithBuildPlugins(Collections.singletonList(plugin(groupId, artifactId)));
    }

    private static MavenProject projectWithBuildPlugins(List<Plugin> plugins) {
        Model model = new Model();
        org.apache.maven.model.Build build = new org.apache.maven.model.Build();
        plugins.forEach(build::addPlugin);
        model.setBuild(build);
        return new MavenProject(model);
    }

    private static Plugin plugin(String groupId, String artifactId) {
        Plugin p = new Plugin();
        p.setGroupId(groupId);
        p.setArtifactId(artifactId);
        return p;
    }
}
