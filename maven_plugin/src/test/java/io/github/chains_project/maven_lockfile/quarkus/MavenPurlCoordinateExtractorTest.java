package io.github.chains_project.maven_lockfile.quarkus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MavenPurlCoordinateExtractorTest {

    private MavenPurlCoordinateExtractor extractor;

    @BeforeEach
    void setUp() {
        extractor = new MavenPurlCoordinateExtractor();
    }

    @Test
    void extractsBasicMavenPurl() throws MojoExecutionException {
        Optional<MavenCoordinate> result =
                extractor.extract("pkg:maven/io.quarkus/quarkus-core@3.2.0.Final?type=jar");
        assertThat(result).isPresent();
        MavenCoordinate coord = result.get();
        assertThat(coord.getGroupId()).isEqualTo("io.quarkus");
        assertThat(coord.getArtifactId()).isEqualTo("quarkus-core");
        assertThat(coord.getVersion()).isEqualTo("3.2.0.Final");
        assertThat(coord.getType()).isEqualTo("jar");
        assertThat(coord.getClassifier()).isNull();
    }

    @Test
    void defaultsTypeToJarWhenMissing() throws MojoExecutionException {
        Optional<MavenCoordinate> result =
                extractor.extract("pkg:maven/io.quarkus/quarkus-core@3.2.0.Final");
        assertThat(result).isPresent();
        assertThat(result.get().getType()).isEqualTo("jar");
    }

    @Test
    void extractsClassifier() throws MojoExecutionException {
        Optional<MavenCoordinate> result =
                extractor.extract("pkg:maven/com.example/example@1.0.0?type=test-jar&classifier=tests");
        assertThat(result).isPresent();
        MavenCoordinate coord = result.get();
        assertThat(coord.getType()).isEqualTo("test-jar");
        assertThat(coord.getClassifier()).isEqualTo("tests");
    }

    @Test
    void ignoresNpmPurl() throws MojoExecutionException {
        Optional<MavenCoordinate> result = extractor.extract("pkg:npm/foo/bar@1.0.0");
        assertThat(result).isEmpty();
    }

    @Test
    void ignoresOciPurl() throws MojoExecutionException {
        Optional<MavenCoordinate> result = extractor.extract("pkg:oci/image@sha256:abc");
        assertThat(result).isEmpty();
    }

    @Test
    void returnsEmptyForBlankInput() throws MojoExecutionException {
        assertThat(extractor.extract("")).isEmpty();
        assertThat(extractor.extract(null)).isEmpty();
        assertThat(extractor.extract("   ")).isEmpty();
    }

    @Test
    void ignoresMalformedNonMavenPurl() throws MojoExecutionException {
        // malformed non-Maven: ignore
        Optional<MavenCoordinate> result = extractor.extract("not-a-purl-at-all");
        assertThat(result).isEmpty();
    }

    @Test
    void failsOnMavenPurlWithMissingVersion() {
        assertThatThrownBy(() -> extractor.extract("pkg:maven/io.quarkus/quarkus-core"))
                .isInstanceOf(MojoExecutionException.class)
                .hasMessageContaining("Missing version");
    }

    @Test
    void extractsDeploymentArtifact() throws MojoExecutionException {
        Optional<MavenCoordinate> result =
                extractor.extract("pkg:maven/io.quarkus/quarkus-rest-jackson-deployment@3.2.0.Final?type=jar");
        assertThat(result).isPresent();
        assertThat(result.get().getArtifactId()).isEqualTo("quarkus-rest-jackson-deployment");
    }
}
