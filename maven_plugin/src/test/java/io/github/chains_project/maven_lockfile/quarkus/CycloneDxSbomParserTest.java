package io.github.chains_project.maven_lockfile.quarkus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CycloneDxSbomParserTest {

    @TempDir
    Path tempDir;

    private CycloneDxSbomParser parser;

    @BeforeEach
    void setUp() {
        parser = new CycloneDxSbomParser(new MavenPurlCoordinateExtractor());
    }

    @Test
    void parsesSingleMavenComponent() throws Exception {
        Path sbom = writeSbom(
                "{\n"
                        + "  \"components\": [\n"
                        + "    {\"purl\": \"pkg:maven/io.quarkus/quarkus-core@3.2.0.Final?type=jar\"}\n"
                        + "  ]\n"
                        + "}");

        Set<MavenCoordinate> result = parser.parse(sbom);

        assertThat(result).hasSize(1);
        MavenCoordinate coord = result.iterator().next();
        assertThat(coord.getGroupId()).isEqualTo("io.quarkus");
        assertThat(coord.getArtifactId()).isEqualTo("quarkus-core");
        assertThat(coord.getVersion()).isEqualTo("3.2.0.Final");
    }

    @Test
    void filtersOutNonMavenComponents() throws Exception {
        Path sbom = writeSbom(
                "{\n"
                        + "  \"components\": [\n"
                        + "    {\"purl\": \"pkg:npm/foo/bar@1.0.0\"},\n"
                        + "    {\"purl\": \"pkg:maven/io.quarkus/quarkus-core@3.2.0.Final?type=jar\"}\n"
                        + "  ]\n"
                        + "}");

        Set<MavenCoordinate> result = parser.parse(sbom);

        assertThat(result).hasSize(1);
        assertThat(result.iterator().next().getGroupId()).isEqualTo("io.quarkus");
    }

    @Test
    void skipsMissingPurlFields() throws Exception {
        Path sbom = writeSbom(
                "{\n"
                        + "  \"components\": [\n"
                        + "    {\"name\": \"no-purl-here\"},\n"
                        + "    {\"purl\": \"pkg:maven/io.quarkus/quarkus-core@3.2.0.Final?type=jar\"}\n"
                        + "  ]\n"
                        + "}");

        Set<MavenCoordinate> result = parser.parse(sbom);
        assertThat(result).hasSize(1);
    }

    @Test
    void returnsEmptySetWhenNoComponentsArray() throws Exception {
        Path sbom = writeSbom("{\"specVersion\": \"1.4\"}");
        Set<MavenCoordinate> result = parser.parse(sbom);
        assertThat(result).isEmpty();
    }

    @Test
    void parsesMultipleComponents() throws Exception {
        Path sbom = writeSbom(
                "{\n"
                        + "  \"components\": [\n"
                        + "    {\"purl\": \"pkg:maven/io.quarkus/quarkus-core@3.2.0.Final?type=jar\"},\n"
                        + "    {\"purl\": \"pkg:maven/io.quarkus/quarkus-rest-jackson-deployment@3.2.0.Final?type=jar\"}\n"
                        + "  ]\n"
                        + "}");

        Set<MavenCoordinate> result = parser.parse(sbom);
        assertThat(result).hasSize(2);
    }

    @Test
    void failsOnInvalidJsonFile() throws Exception {
        Path sbom = writeSbom("not-json-at-all");
        assertThatThrownBy(() -> parser.parse(sbom)).isInstanceOf(MojoExecutionException.class);
    }

    @Test
    void failsWhenFileDoesNotExist() {
        Path nonExistent = tempDir.resolve("missing.json");
        assertThatThrownBy(() -> parser.parse(nonExistent)).isInstanceOf(MojoExecutionException.class);
    }

    private Path writeSbom(String content) throws IOException {
        Path file = tempDir.resolve("sbom.json");
        Files.writeString(file, content);
        return file;
    }
}
