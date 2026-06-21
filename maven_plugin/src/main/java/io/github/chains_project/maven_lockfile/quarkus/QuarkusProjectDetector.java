package io.github.chains_project.maven_lockfile.quarkus;

import org.apache.maven.project.MavenProject;

public class QuarkusProjectDetector {

    public boolean isQuarkusProject(MavenProject project) {
        if (project == null || project.getBuildPlugins() == null) {
            return false;
        }
        return project.getBuildPlugins().stream()
                .anyMatch(plugin -> "io.quarkus".equals(plugin.getGroupId())
                        && "quarkus-maven-plugin".equals(plugin.getArtifactId()));
    }
}
