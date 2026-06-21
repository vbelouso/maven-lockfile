package io.github.chains_project.maven_lockfile.quarkus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Test;

class QuarkusModeTest {

    @Test
    void parseProd() throws MojoExecutionException {
        List<QuarkusMode> modes = QuarkusMode.parse("prod");
        assertThat(modes).containsExactly(QuarkusMode.PROD);
    }

    @Test
    void parseTest() throws MojoExecutionException {
        List<QuarkusMode> modes = QuarkusMode.parse("test");
        assertThat(modes).containsExactly(QuarkusMode.TEST);
    }

    @Test
    void parseProdAndTest() throws MojoExecutionException {
        List<QuarkusMode> modes = QuarkusMode.parse("prod,test");
        assertThat(modes).containsExactly(QuarkusMode.PROD, QuarkusMode.TEST);
    }

    @Test
    void parseWithWhitespace() throws MojoExecutionException {
        List<QuarkusMode> modes = QuarkusMode.parse(" prod , test ");
        assertThat(modes).containsExactly(QuarkusMode.PROD, QuarkusMode.TEST);
    }

    @Test
    void deduplicatesModes() throws MojoExecutionException {
        List<QuarkusMode> modes = QuarkusMode.parse("prod,prod");
        assertThat(modes).hasSize(1).containsExactly(QuarkusMode.PROD);
    }

    @Test
    void rejectsDevMode() {
        assertThatThrownBy(() -> QuarkusMode.parse("dev"))
                .isInstanceOf(MojoExecutionException.class)
                .hasMessageContaining("Unsupported Quarkus mode 'dev'");
    }

    @Test
    void rejectsUnknownMode() {
        assertThatThrownBy(() -> QuarkusMode.parse("unknown"))
                .isInstanceOf(MojoExecutionException.class)
                .hasMessageContaining("Unsupported Quarkus mode 'unknown'");
    }

    @Test
    void rejectsEmptyString() {
        assertThatThrownBy(() -> QuarkusMode.parse(""))
                .isInstanceOf(MojoExecutionException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> QuarkusMode.parse(null))
                .isInstanceOf(MojoExecutionException.class);
    }

    @Test
    void cliValues() {
        assertThat(QuarkusMode.PROD.cliValue()).isEqualTo("prod");
        assertThat(QuarkusMode.TEST.cliValue()).isEqualTo("test");
    }
}
