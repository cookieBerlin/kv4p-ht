package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.junit.Test;

public class ChangelogTest {
    @Test public void headingsItemsAndParagraphsAreRead() {
        List<Changelog.Block> blocks = Changelog.parse(
            "# Changelog\n\nNew things.\n\n## Unreleased\n\n### Added\n\n- A *bold*\n  second line.\n- B\n");

        assertEquals(5, blocks.size());
        assertEquals(Changelog.Kind.PARAGRAPH, blocks.get(0).kind);
        assertEquals(Changelog.Kind.SECTION, blocks.get(1).kind);
        assertEquals("Unreleased", blocks.get(1).text);
        assertEquals(Changelog.Kind.GROUP, blocks.get(2).kind);
        assertEquals("A bold second line.", blocks.get(3).text);
        assertEquals("B", blocks.get(4).text);
    }

    @Test public void theBundledChangelogHasAnUnreleasedSection() throws IOException {
        String markdown = new String(Files.readAllBytes(Paths.get("src/main/assets/CHANGELOG.md")),
            StandardCharsets.UTF_8);

        assertTrue(Changelog.parse(markdown).stream()
            .anyMatch(block -> block.kind == Changelog.Kind.SECTION && "Unreleased".equals(block.text)));
    }

    @Test public void onlyAnUpdateToAVersionWithItsOwnSectionIsOffered() {
        List<Changelog.Block> blocks = Changelog.parse(
            "## Unreleased\n\n- soon\n\n## 2.0 \u2013 2026-01-01\n\n### Added\n\n- this\n\n## 1.0\n\n- old\n");

        assertTrue(Changelog.offer(blocks, "2.0", null).isEmpty());
        assertTrue(Changelog.offer(blocks, "2.0", "2.0").isEmpty());
        assertTrue(Changelog.offer(blocks, "3.0", "2.0").isEmpty());
        assertEquals(2, Changelog.offer(blocks, "2.0", "1.0").size());
        assertEquals("this", Changelog.offer(blocks, "2.0", "1.0").get(1).text);
    }
}
