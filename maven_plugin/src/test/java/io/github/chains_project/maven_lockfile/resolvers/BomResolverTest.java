package io.github.chains_project.maven_lockfile.resolvers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Properties;
import org.apache.maven.model.Model;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;

class BomResolverTest {

    @Test
    void resolvesProjectVersionPlaceholder() {
        BomResolver resolver = new BomResolver(null, List.of(), null);
        MavenProject project = createProject("com.example", "demo", "1.2.3", new Properties());

        String resolved = resolver.resolvePlaceholder("${project.version}", project);

        assertThat(resolved).isEqualTo("1.2.3");
    }

    @Test
    void resolvesProjectGroupIdPlaceholder() {
        BomResolver resolver = new BomResolver(null, List.of(), null);
        MavenProject project = createProject("com.example", "demo", "1.2.3", new Properties());

        String resolved = resolver.resolvePlaceholder("${project.groupId}", project);

        assertThat(resolved).isEqualTo("com.example");
    }

    @Test
    void resolvesModelPropertyAndNestedPlaceholder() {
        BomResolver resolver = new BomResolver(null, List.of(), null);
        Properties props = new Properties();
        props.setProperty("quarkus.platform.version", "${project.version}");
        MavenProject project = createProject("io.quarkus.platform", "quarkus-bom", "3.29.4", props);

        String resolved = resolver.resolvePlaceholder("${quarkus.platform.version}", project);

        assertThat(resolved).isEqualTo("3.29.4");
    }

    @Test
    void leavesUnknownPlaceholderAsIs() {
        BomResolver resolver = new BomResolver(null, List.of(), null);
        MavenProject project = createProject("com.example", "demo", "1.2.3", new Properties());

        String resolved = resolver.resolvePlaceholder("${does.not.exist}", project);

        assertThat(resolved).isEqualTo("${does.not.exist}");
    }

    private static MavenProject createProject(String groupId, String artifactId, String version, Properties props) {
        Model model = new Model();
        model.setGroupId(groupId);
        model.setArtifactId(artifactId);
        model.setVersion(version);
        model.setProperties(props);

        MavenProject project = new MavenProject(model);
        project.setOriginalModel(model);
        return project;
    }
}
