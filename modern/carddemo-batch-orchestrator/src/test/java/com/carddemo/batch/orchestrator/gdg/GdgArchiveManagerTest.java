package com.carddemo.batch.orchestrator.gdg;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GdgArchiveManagerTest {

    @TempDir
    Path tempDir;

    @Test
    void allocatesGenerationsResolvesRelativeOffsetsArchivesAndPrunes() throws IOException {
        GdgArchiveManager manager = new GdgArchiveManager(tempDir);

        GdgGeneration g1 = manager.allocateNextGeneration("transact.bkup");
        GdgGeneration g2 = manager.allocateNextGeneration("TRANSACT.BKUP");
        GdgGeneration g3 = manager.resolveRelativeGeneration("TRANSACT.BKUP", 1).orElseThrow();

        assertEquals("G0001V00", g1.generationId());
        assertEquals("G0002V00", g2.generationId());
        assertEquals("G0003V00", g3.generationId());
        assertTrue(Files.isDirectory(g1.path()));
        assertTrue(Files.isDirectory(g3.path()));

        assertEquals("G0003V00", manager.resolveRelativeGeneration("TRANSACT.BKUP", 0).orElseThrow().generationId());
        assertEquals("G0002V00", manager.resolveRelativeGeneration("TRANSACT.BKUP", -1).orElseThrow().generationId());
        assertEquals("G0001V00", manager.resolveRelativeGeneration("TRANSACT.BKUP", -2).orElseThrow().generationId());
        assertTrue(manager.resolveRelativeGeneration("TRANSACT.BKUP", -3).isEmpty());

        Path source = tempDir.resolve("sample.txt");
        Files.writeString(source, "backup-payload");
        Path archived = manager.archiveFile("TRANSACT.BKUP", source);
        assertTrue(Files.isRegularFile(archived));
        assertTrue(archived.toString().contains("G0004V00"));
        assertEquals("backup-payload", Files.readString(archived));
        assertEquals(List.of(archived.toAbsolutePath().normalize().toString()),
                manager.listArtifactPaths(archived.getParent()));

        int pruned = manager.prune("TRANSACT.BKUP", 2);
        assertEquals(2, pruned);
        List<GdgGeneration> remaining = manager.listGenerations("TRANSACT.BKUP");
        assertEquals(List.of("G0003V00", "G0004V00"),
                remaining.stream().map(GdgGeneration::generationId).toList());
        assertFalse(Files.exists(g1.path()));
        assertFalse(Files.exists(g2.path()));
    }
}
