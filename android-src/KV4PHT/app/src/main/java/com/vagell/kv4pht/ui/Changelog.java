package com.vagell.kv4pht.ui;

import java.util.ArrayList;
import java.util.List;

/** Reads the headings, list items and paragraphs of the bundled CHANGELOG.md (ADR-0069). */
final class Changelog {
    enum Kind { SECTION, GROUP, ITEM, PARAGRAPH }

    static final class Block {
        final Kind kind;
        final String text;

        Block(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    private Changelog() {
    }

    /**
     * The section of {@code version}, to show once after an update from another one. Empty after a
     * first installation, without an update, or when the version has no section of its own.
     */
    static List<Block> offer(List<Block> blocks, String version, String seen) {
        List<Block> section = new ArrayList<>();
        if (seen == null || seen.equals(version)) {
            return section;
        }
        boolean inside = false;
        for (Block block : blocks) {
            if (block.kind == Kind.SECTION) {
                inside = block.text.equals(version) || block.text.startsWith(version + " ");
            } else if (inside) {
                section.add(block);
            }
        }
        return section;
    }

    static List<Block> parse(String markdown) {
        List<Block> blocks = new ArrayList<>();
        boolean continues = false;
        for (String raw : markdown.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("# ")) {
                continues = false;
            } else if (line.startsWith("## ")) {
                blocks.add(new Block(Kind.SECTION, plain(line.substring(3))));
                continues = false;
            } else if (line.startsWith("### ")) {
                blocks.add(new Block(Kind.GROUP, plain(line.substring(4))));
                continues = false;
            } else if (line.startsWith("- ")) {
                blocks.add(new Block(Kind.ITEM, plain(line.substring(2))));
                continues = true;
            } else if (continues) {
                Block last = blocks.remove(blocks.size() - 1);
                blocks.add(new Block(last.kind, last.text + " " + plain(line)));
            } else {
                blocks.add(new Block(Kind.PARAGRAPH, plain(line)));
                continues = true;
            }
        }
        return blocks;
    }

    /** The app shows no emphasis, so its marks go. */
    private static String plain(String text) {
        return text.replace("*", "").replace("`", "").trim();
    }
}
