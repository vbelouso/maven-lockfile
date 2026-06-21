package io.github.chains_project.maven_lockfile.quarkus;

import io.github.chains_project.maven_lockfile.reporting.PluginLogManager;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.invoker.DefaultInvocationRequest;
import org.apache.maven.shared.invoker.DefaultInvoker;
import org.apache.maven.shared.invoker.InvocationRequest;
import org.apache.maven.shared.invoker.InvocationResult;
import org.apache.maven.shared.invoker.Invoker;
import org.apache.maven.shared.invoker.MavenInvocationException;

public class ForkedQuarkusSbomResolver {

    private final CycloneDxSbomParser sbomParser;

    public ForkedQuarkusSbomResolver() {
        this.sbomParser = new CycloneDxSbomParser(new MavenPurlCoordinateExtractor());
    }

    public Set<MavenCoordinate> resolve(
            MavenProject project, MavenSession session, QuarkusLockfileConfig config)
            throws MojoExecutionException {
        Set<MavenCoordinate> all = new LinkedHashSet<>();
        for (QuarkusMode mode : config.getModes()) {
            all.addAll(resolveForMode(project, session, mode, config));
        }
        return all;
    }

    private Set<MavenCoordinate> resolveForMode(
            MavenProject project, MavenSession session, QuarkusMode mode, QuarkusLockfileConfig config)
            throws MojoExecutionException {

        Path outputFile = project.getBasedir()
                .toPath()
                .resolve("target/maven-lockfile/quarkus-sbom")
                .resolve(project.getArtifactId() + "-" + mode.cliValue() + "-dependency-cyclonedx.json");

        try {
            Files.createDirectories(outputFile.getParent());
        } catch (IOException e) {
            throw new MojoExecutionException(
                    "Could not create output directory for Quarkus SBOM: " + outputFile.getParent(), e);
        }

        InvocationRequest request = buildRequest(project, session, mode, outputFile);
        Invoker invoker = buildInvoker(session);

        PluginLogManager.getLog()
                .info(String.format(
                        "[maven-lockfile] Invoking quarkus:dependency-sbom for module '%s' mode='%s'",
                        project.getArtifactId(), mode.cliValue()));

        InvocationResult result = executeWithTimeout(
                invoker, request, config.getSbomResolverTimeoutSeconds(),
                project.getArtifactId(), mode.cliValue());

        if (result.getExitCode() != 0) {
            String extra = result.getExecutionException() != null
                    ? " Cause: " + result.getExecutionException().getMessage()
                    : "";
            throw new MojoExecutionException(String.format(
                    "Failed to generate Quarkus dependency SBOM for module '%s' and mode '%s'.%n"
                            + "maven-lockfile invokes the target project's quarkus:dependency-sbom goal to "
                            + "discover Quarkus build-time dependencies. Ensure the project uses a Quarkus "
                            + "version that supports dependency SBOM generation.%n"
                            + "Underlying Maven invocation failed with exit code %d. Output file: %s.%s",
                    project.getArtifactId(), mode.cliValue(), result.getExitCode(), outputFile, extra));
        }

        if (!Files.exists(outputFile)) {
            throw new MojoExecutionException(String.format(
                    "quarkus:dependency-sbom completed for module '%s' mode '%s' but output file was not created: %s",
                    project.getArtifactId(), mode.cliValue(), outputFile));
        }

        return sbomParser.parse(outputFile);
    }

    private InvocationRequest buildRequest(
            MavenProject project, MavenSession session, QuarkusMode mode, Path outputFile) {
        InvocationRequest request = new DefaultInvocationRequest();

        MavenProject topLevel = session.getTopLevelProject();
        request.setPomFile(topLevel.getFile());

        // Multi-module: target specific module and build its upstream deps
        if (!project.getBasedir().equals(topLevel.getBasedir())) {
            String relativePath = topLevel.getBasedir()
                    .toPath()
                    .relativize(project.getBasedir().toPath())
                    .toString();
            request.setProjects(Collections.singletonList(relativePath));
            request.setAlsoMake(true);
        }

        request.setGoals(Collections.singletonList("quarkus:dependency-sbom"));
        request.setBatchMode(true);
        request.setNoTransferProgress(true);

        Properties props = new Properties();
        props.setProperty("mode", mode.cliValue());
        props.setProperty("quarkus.dependency.sbom.output-file", outputFile.toAbsolutePath().toString());
        props.setProperty("quarkus.dependency.sbom.format", "json");
        request.setProperties(props);

        // Propagate settings and local repository
        File userSettings = session.getRequest().getUserSettingsFile();
        if (userSettings != null && userSettings.isFile()) {
            request.setUserSettingsFile(userSettings);
        }
        File localRepoDir =
                session.getRepositorySession().getLocalRepository().getBasedir();
        if (localRepoDir != null) {
            request.setLocalRepositoryDirectory(localRepoDir);
        }

        request.setOutputHandler(line -> PluginLogManager.getLog().debug("[quarkus-sbom] " + line));
        request.setErrorHandler(line -> PluginLogManager.getLog().warn("[quarkus-sbom] " + line));

        return request;
    }

    private Invoker buildInvoker(MavenSession session) {
        DefaultInvoker invoker = new DefaultInvoker();

        String mavenHomeProp = System.getProperty("maven.home");
        if (mavenHomeProp != null && !mavenHomeProp.isEmpty()) {
            File mavenHome = new File(mavenHomeProp);
            if (mavenHome.isDirectory()) {
                invoker.setMavenHome(mavenHome);
            }
        }

        // Prefer Maven wrapper at reactor root
        File reactorRoot = session.getTopLevelProject().getBasedir();
        File mvnw = new File(reactorRoot, "mvnw");
        File mvnwCmd = new File(reactorRoot, "mvnw.cmd");
        if (mvnw.isFile()) {
            invoker.setMavenExecutable(mvnw);
        } else if (mvnwCmd.isFile()) {
            invoker.setMavenExecutable(mvnwCmd);
        }

        return invoker;
    }

    private InvocationResult executeWithTimeout(
            Invoker invoker,
            InvocationRequest request,
            int timeoutSeconds,
            String moduleId,
            String mode)
            throws MojoExecutionException {

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<InvocationResult> future = executor.submit(() -> {
                try {
                    return invoker.execute(request);
                } catch (MavenInvocationException e) {
                    throw new RuntimeException("Maven invocation failed for quarkus:dependency-sbom", e);
                }
            });
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new MojoExecutionException(String.format(
                    "Quarkus SBOM generation timed out after %d seconds for module '%s' mode '%s'.",
                    timeoutSeconds, moduleId, mode));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MojoExecutionException(
                    "Interrupted while waiting for Quarkus SBOM generation for module '" + moduleId + "'");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw new MojoExecutionException(
                    "Quarkus SBOM generation failed for module '" + moduleId + "' mode '" + mode + "': "
                            + (cause != null ? cause.getMessage() : e.getMessage()));
        } finally {
            executor.shutdownNow();
        }
    }
}
