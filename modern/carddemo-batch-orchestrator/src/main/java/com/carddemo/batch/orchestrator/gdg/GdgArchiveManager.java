package com.carddemo.batch.orchestrator.gdg;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * z/OS GDG (Generation Data Group) style versioned output directory and archival manager.
 *
 * <p>Stores generations as {@code <baseDir>/<DATASET_GROUP>/G0001V00}, {@code G0002V00}, etc.,
 * supporting relative generation resolution ({@code (+1)}, {@code (0)}, {@code (-1)}, ...) and
 * retention pruning ({@code LIMIT(n) SCRATCH}).
 */
@Service
public class GdgArchiveManager {

    private static final Pattern GENERATION_PATTERN = Pattern.compile("^G(\\d{4})V(\\d{2})$");

    private final Path baseDirectory;

    @Autowired
    public GdgArchiveManager(
            @Value("${carddemo.batch.gdg-base-dir:${java.io.tmpdir}/carddemo-gdg}") String baseDir) {
        this(Path.of(baseDir));
    }

    public GdgArchiveManager(Path baseDirectory) {
        this.baseDirectory = baseDirectory.toAbsolutePath().normalize();
    }

    public Path getBaseDirectory() {
        return baseDirectory;
    }

    /**
     * Allocates the next generation {@code (+1)} for the given dataset group and creates its directory.
     */
    public synchronized GdgGeneration allocateNextGeneration(String datasetGroup) {
        String normalized = normalizeGroupName(datasetGroup);
        Path groupDir = baseDirectory.resolve(normalized);
        try {
            Files.createDirectories(groupDir);
            int nextNum = listGenerations(normalized).stream()
                    .mapToInt(GdgGeneration::generationNumber)
                    .max()
                    .orElse(0) + 1;
            if (nextNum > 9999) {
                throw new IllegalStateException("GDG generation limit 9999 exceeded for " + normalized);
            }
            String genId = formatGenerationId(nextNum);
            Path genDir = groupDir.resolve(genId);
            Files.createDirectories(genDir);
            return new GdgGeneration(normalized, nextNum, genId, genDir, Instant.now());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to allocate GDG generation for " + normalized, e);
        }
    }

    /**
     * Resolves a z/OS relative generation reference:
     * <ul>
     *   <li>{@code +1} allocates a new generation</li>
     *   <li>{@code 0} returns the latest generation</li>
     *   <li>{@code -1} returns the previous generation, etc.</li>
     * </ul>
     */
    public Optional<GdgGeneration> resolveRelativeGeneration(String datasetGroup, int relativeOffset) {
        if (relativeOffset == 1) {
            return Optional.of(allocateNextGeneration(datasetGroup));
        }
        if (relativeOffset > 1) {
            throw new IllegalArgumentException("Unsupported positive GDG offset: +" + relativeOffset);
        }
        List<GdgGeneration> generations = listGenerations(datasetGroup);
        int index = generations.size() - 1 + relativeOffset;
        if (index < 0 || index >= generations.size()) {
            return Optional.empty();
        }
        return Optional.of(generations.get(index));
    }

    /**
     * Lists all existing generations for a dataset group in ascending generation order.
     */
    public List<GdgGeneration> listGenerations(String datasetGroup) {
        String normalized = normalizeGroupName(datasetGroup);
        Path groupDir = baseDirectory.resolve(normalized);
        if (!Files.isDirectory(groupDir)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(groupDir)) {
            return stream
                    .filter(Files::isDirectory)
                    .map(path -> parseGeneration(normalized, path))
                    .flatMap(Optional::stream)
                    .sorted(Comparator.comparingInt(GdgGeneration::generationNumber))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list GDG generations for " + normalized, e);
        }
    }

    /**
     * Archives an existing file into a newly allocated {@code (+1)} generation directory.
     */
    public Path archiveFile(String datasetGroup, Path sourceFile) {
        if (sourceFile == null || !Files.isRegularFile(sourceFile)) {
            throw new IllegalArgumentException("Source file does not exist: " + sourceFile);
        }
        GdgGeneration generation = allocateNextGeneration(datasetGroup);
        Path target = generation.path().resolve(sourceFile.getFileName());
        try {
            return Files.copy(sourceFile, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to archive file " + sourceFile + " into " + target, e);
        }
    }

    /**
     * Prunes older generations so that at most {@code retentionLimit} latest generations remain.
     *
     * @return number of generations deleted
     */
    public synchronized int prune(String datasetGroup, int retentionLimit) {
        if (retentionLimit < 0) {
            throw new IllegalArgumentException("retentionLimit must be >= 0");
        }
        List<GdgGeneration> generations = listGenerations(datasetGroup);
        int excess = generations.size() - retentionLimit;
        if (excess <= 0) {
            return 0;
        }
        for (int i = 0; i < excess; i++) {
            deleteRecursively(generations.get(i).path());
        }
        return excess;
    }

    /**
     * Lists regular files inside a generation directory in deterministic sorted order.
     */
    public List<String> listArtifactPaths(Path directory) {
        if (directory == null || !Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(directory)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(Path::toAbsolutePath)
                    .map(Path::normalize)
                    .map(Path::toString)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to inspect artifacts in " + directory, e);
        }
    }

    public static String formatGenerationId(int generationNumber) {
        return String.format(Locale.ROOT, "G%04dV00", generationNumber);
    }

    public static String normalizeGroupName(String datasetGroup) {
        if (datasetGroup == null || datasetGroup.isBlank()) {
            throw new IllegalArgumentException("datasetGroup must not be blank");
        }
        String cleaned = datasetGroup.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9._-]", "_");
        if (cleaned.contains("..")) {
            throw new IllegalArgumentException("Invalid datasetGroup: " + datasetGroup);
        }
        return cleaned;
    }

    private Optional<GdgGeneration> parseGeneration(String datasetGroup, Path path) {
        String name = path.getFileName().toString();
        Matcher matcher = GENERATION_PATTERN.matcher(name);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        int genNum = Integer.parseInt(matcher.group(1));
        Instant createdAt;
        try {
            createdAt = Files.getLastModifiedTime(path).toInstant();
        } catch (IOException e) {
            createdAt = Instant.EPOCH;
        }
        return Optional.of(new GdgGeneration(datasetGroup, genNum, name, path.toAbsolutePath().normalize(), createdAt));
    }

    private void deleteRecursively(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete GDG directory " + root, e);
        }
    }
}
