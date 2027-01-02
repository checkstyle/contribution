///////////////////////////////////////////////////////////////////////////////////////////////
// checkstyle: Checks Java source code and other text files for adherence to a set of rules.
// Copyright (C) 2001-2026 the original author or authors.
//
// This library is free software; you can redistribute it and/or
// modify it under the terms of the GNU Lesser General Public
// License as published by the Free Software Foundation; either
// version 2.1 of the License, or (at your option) any later version.
//
// This library is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
// Lesser General Public License for more details.
//
// You should have received a copy of the GNU Lesser General Public
// License along with this library; if not, write to the Free Software
// Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
///////////////////////////////////////////////////////////////////////////////////////////////

package com.github.checkstyle.site;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

import com.github.checkstyle.Main;
import com.github.checkstyle.data.CheckstyleRecord;
import com.github.checkstyle.data.DiffReport;
import com.github.checkstyle.internal.AbstractTest;
import com.github.checkstyle.parser.CheckstyleReportsParser;

public class InlineMessageDiffTest extends AbstractTest {

    private static final String DEL_CLASS = "class=\"msg-diff-del\"";
    private static final String ADD_CLASS = "class=\"msg-diff-add\"";
    private static final String CHECK_SRC =
            "com.puppycrawl.tools.checkstyle.checks.naming.LocalVariableNameCheck";

    private static CheckstyleRecord rec(int index, int line, int col, String sev,
            String source, String msg) {
        return new CheckstyleRecord(index, line, col, sev, source, msg, null);
    }

    private static String stripTagsToRawText(String html) {
        return html.replace("<br />\n", "\n")
                .replaceAll("<span class=\"msg-diff-(?:del|add)\">", "")
                .replace("</span>", "")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&#39;", "'")
                .replace("&amp;", "&");
    }

    @Test
    public void testConstructor() throws Exception {
        assertUtilsClassHasPrivateConstructor(InlineMessageDiff.class);
    }

    @Test
    public void testIssue186LocalVariableNameExample() {
        final String baseMsg =
                "Local variable name 'dS' must match pattern '^[a-z][a-z0-9][a-zA-Z0-9]*$'.";
        final String patchMsg =
                "Local variable name 'dS' must match pattern '^[a-z]([a-z0-9][a-zA-Z0-9]*)?$'.";
        final List<CheckstyleRecord> records = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 1444, 27, "warning",
                        CHECK_SRC, baseMsg),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 1444, 27, "warning",
                        CHECK_SRC, patchMsg));

        final List<String> htmls = InlineMessageDiff.formatMessages(records);
        Assert.assertEquals(2, htmls.size());
        Assert.assertFalse("Pure insertion must not highlight base row: " + htmls.get(0),
                htmls.get(0).contains(DEL_CLASS));
        Assert.assertTrue("Patch row must highlight '(' and ')?' separately: " + htmls.get(1),
                htmls.get(1).contains("<span class=\"msg-diff-add\">(</span>"
                        + "[a-z0-9][a-zA-Z0-9]*"
                        + "<span class=\"msg-diff-add\">)?</span>"));
        Assert.assertEquals(baseMsg, stripTagsToRawText(htmls.get(0)));
        Assert.assertEquals(patchMsg, stripTagsToRawText(htmls.get(1)));
    }

    @Test
    public void testDisjointEditsAndEscaping() {
        final String baseMsg = "Alpha one & Beta <tag> \"q\" 's'";
        final String patchMsg = "Alpha two & Gamma <tag> \"q\" 's'";
        final List<CheckstyleRecord> records = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 11, 5, "warning",
                        CHECK_SRC, baseMsg),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 11, 5, "warning",
                        CHECK_SRC, patchMsg));

        final List<String> htmls = InlineMessageDiff.formatMessages(records);
        Assert.assertTrue(htmls.get(0).contains(DEL_CLASS));
        Assert.assertTrue(htmls.get(1).contains(ADD_CLASS));
        Assert.assertTrue("Unchanged island ' &amp; ' must stay plain: " + htmls.get(0),
                htmls.get(0).contains("</span> &amp; <span class=\"msg-diff-del\">"));
        Assert.assertFalse("Raw <tag> must never leak: " + htmls.get(0),
                htmls.get(0).contains("<tag>"));
        Assert.assertTrue("Escaped &lt;tag&gt; must appear once: " + htmls.get(0),
                htmls.get(0).contains("&lt;tag&gt;"));
        Assert.assertEquals(baseMsg, stripTagsToRawText(htmls.get(0)));
        Assert.assertEquals(patchMsg, stripTagsToRawText(htmls.get(1)));
    }

    @Test
    public void testPureInsertAndPureDelete() {
        final List<CheckstyleRecord> insertPair = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 1, 1, "warning",
                        CHECK_SRC, "hello ."),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 1, 1, "warning",
                        CHECK_SRC, "hello world."));
        final List<String> insertHtml = InlineMessageDiff.formatMessages(insertPair);
        Assert.assertFalse(insertHtml.get(0).contains(DEL_CLASS));
        Assert.assertEquals("hello <span class=\"msg-diff-add\">world</span>.", insertHtml.get(1));

        final List<CheckstyleRecord> deletePair = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 1, 1, "warning",
                        CHECK_SRC, "hello world."),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 1, 1, "warning",
                        CHECK_SRC, "hello ."));
        final List<String> deleteHtml = InlineMessageDiff.formatMessages(deletePair);
        Assert.assertEquals("hello <span class=\"msg-diff-del\">world</span>.", deleteHtml.get(0));
        Assert.assertFalse(deleteHtml.get(1).contains(ADD_CLASS));
    }

    @Test
    public void testReversedLexicalOrderUsesReportIndex() {
        final List<CheckstyleRecord> records = Arrays.asList(
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 5, 2, "warning",
                        CHECK_SRC, "Apple new"),
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 5, 2, "warning",
                        CHECK_SRC, "Zebra old"));

        final List<String> htmls = InlineMessageDiff.formatMessages(records);
        Assert.assertTrue("Patch record at index 0 must use add class: " + htmls.get(0),
                htmls.get(0).contains(ADD_CLASS));
        Assert.assertFalse(htmls.get(0).contains(DEL_CLASS));
        Assert.assertTrue("Base record at index 1 must use del class: " + htmls.get(1),
                htmls.get(1).contains(DEL_CLASS));
        Assert.assertFalse(htmls.get(1).contains(ADD_CLASS));
    }

    @Test
    public void testDuplicateRemovedBeforePairingAndAmbiguousStayPlain() {
        final DiffReport report = new DiffReport();
        report.addRecords(Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 15, 5, "warning",
                        CHECK_SRC, "Exact dup"),
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 15, 5, "warning",
                        CHECK_SRC, "Old value")),
                "A.java");
        report.addRecords(Arrays.asList(
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 15, 5, "warning",
                        CHECK_SRC, "Exact dup"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 15, 5, "warning",
                        CHECK_SRC, "New value")),
                "A.java");
        final List<CheckstyleRecord> residual = report.getRecords().get("A.java");
        Assert.assertEquals(2, residual.size());
        final List<String> htmls = InlineMessageDiff.formatMessages(residual);
        Assert.assertTrue(htmls.get(0).contains(ADD_CLASS));
        Assert.assertTrue(htmls.get(1).contains(DEL_CLASS));

        final List<CheckstyleRecord> ambiguous = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 16, 5, "warning",
                        CHECK_SRC, "Old 1"),
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 16, 5, "warning",
                        CHECK_SRC, "Old 2"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 16, 5, "warning",
                        CHECK_SRC, "New 1"));
        for (String html : InlineMessageDiff.formatMessages(ambiguous)) {
            Assert.assertFalse(html.contains(DEL_CLASS));
            Assert.assertFalse(html.contains(ADD_CLASS));
        }

        final List<CheckstyleRecord> unknownIndex = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 16, 5, "warning",
                        CHECK_SRC, "Old 1"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 16, 5, "warning",
                        CHECK_SRC, "New 1"),
                rec(CheckstyleReportsParser.DIFF_REPORT_INDEX, 16, 5, "warning",
                        CHECK_SRC, "Other"));
        for (String html : InlineMessageDiff.formatMessages(unknownIndex)) {
            Assert.assertFalse(html.contains(DEL_CLASS));
            Assert.assertFalse(html.contains(ADD_CLASS));
        }
    }

    @Test
    public void testMismatchesAndMissingColumns() {
        final List<CheckstyleRecord> mismatches = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 1, 1, "warning", "Alpha", "old a"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 1, 1, "warning", "Beta", "new a"),
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 2, 1, "warning", "Alpha", "old b"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 3, 1, "warning", "Alpha", "new b"),
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 4, 1, "warning", "Alpha", "old c"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 4, 2, "warning", "Alpha", "new c"),
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 5, 1, "warning", "Alpha", "old d"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 5, 1, "error", "Alpha", "new d"));
        for (String html : InlineMessageDiff.formatMessages(mismatches)) {
            Assert.assertFalse("Mismatched keys must remain plain: " + html,
                    html.contains(DEL_CLASS) || html.contains(ADD_CLASS));
        }

        final List<CheckstyleRecord> missingCol = Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 17, -1, "error",
                        CHECK_SRC, "Missing col old"),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 17, -1, "error",
                        CHECK_SRC, "Missing col new"));
        final List<String> missingColHtml = InlineMessageDiff.formatMessages(missingCol);
        Assert.assertTrue(missingColHtml.get(0).contains(DEL_CLASS));
        Assert.assertTrue(missingColHtml.get(1).contains(ADD_CLASS));
    }

    @Test
    public void testUnicodeNewlinesAndLongMessageGuard() {
        final String eAcute = Character.toString(0x00E9);
        final String iDiaeresis = Character.toString(0x00EF);
        final String grin = Character.toString(0x1F600);
        final String sunglasses = Character.toString(0x1F60E);
        final String unicodeBase = "Unicode caf" + eAcute + " na" + iDiaeresis + "ve "
                + grin + " old";
        final String unicodePatch = "Unicode caf" + eAcute + " na" + iDiaeresis + "ve "
                + sunglasses + " new";
        final List<String> unicodeHtml = InlineMessageDiff.formatMessages(Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 18, 3, "warning",
                        CHECK_SRC, unicodeBase),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 18, 3, "warning",
                        CHECK_SRC, unicodePatch)));
        Assert.assertTrue("Emoji code point must stay intact: " + unicodeHtml.get(0),
                unicodeHtml.get(0).contains(
                        "<span class=\"msg-diff-del\">" + grin + "</span>"
                                + " <span class=\"msg-diff-del\">old</span>"));
        Assert.assertTrue("Emoji code point must stay intact: " + unicodeHtml.get(1),
                unicodeHtml.get(1).contains(
                        "<span class=\"msg-diff-add\">" + sunglasses + "</span>"
                                + " <span class=\"msg-diff-add\">new</span>"));
        Assert.assertEquals(unicodeBase, stripTagsToRawText(unicodeHtml.get(0)));
        Assert.assertEquals(unicodePatch, stripTagsToRawText(unicodeHtml.get(1)));

        final String newlineBase = "Line one\nLine two old\nLine three";
        final String newlinePatch = "Line one\nLine two new\nLine three";
        final List<String> newlineHtml = InlineMessageDiff.formatMessages(Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 19, 3, "warning",
                        CHECK_SRC, newlineBase),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 19, 3, "warning",
                        CHECK_SRC, newlinePatch)));
        Assert.assertFalse("Break markup must stay outside spans",
                newlineHtml.get(0).matches("(?s).*<span[^>]*>[^<]*<br />.*"));
        Assert.assertEquals(newlineBase, stripTagsToRawText(newlineHtml.get(0)));
        Assert.assertEquals(newlinePatch, stripTagsToRawText(newlineHtml.get(1)));

        final String multiLineChangedBase = "prefix a\nb suffix";
        final String multiLineChangedPatch = "prefix x\ny suffix";
        final List<String> mlHtml = InlineMessageDiff.formatMessages(Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 20, 1, "warning",
                        CHECK_SRC, multiLineChangedBase),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 20, 1, "warning",
                        CHECK_SRC, multiLineChangedPatch)));
        Assert.assertEquals(multiLineChangedBase, stripTagsToRawText(mlHtml.get(0)));
        Assert.assertEquals(multiLineChangedPatch, stripTagsToRawText(mlHtml.get(1)));
        Assert.assertTrue(mlHtml.get(0).contains("</span><br />\n<span class=\"msg-diff-del\">"));

        final String longBase = "a".repeat(1500);
        final String longPatch = "b".repeat(1500);
        final List<String> longHtml = InlineMessageDiff.formatMessages(Arrays.asList(
                rec(CheckstyleReportsParser.BASE_REPORT_INDEX, 21, 1, "warning",
                        CHECK_SRC, longBase),
                rec(CheckstyleReportsParser.PATCH_REPORT_INDEX, 21, 1, "warning",
                        CHECK_SRC, longPatch)));
        Assert.assertEquals(longBase, longHtml.get(0));
        Assert.assertEquals(longPatch, longHtml.get(1));

        final List<String> singleHtml = InlineMessageDiff.formatMessages(
                Collections.singletonList(rec(CheckstyleReportsParser.PATCH_REPORT_INDEX,
                        1, 1, "warning", CHECK_SRC, "only patch <x>")));
        Assert.assertEquals(Collections.singletonList("only patch &lt;x&gt;"), singleHtml);
    }

    @Test
    public void testEndToEndHtmlPreservesStructureAndSingleReport() throws Exception {
        final File repoDir = folder.newFolder("repo");
        final Path file1 = repoDir.toPath().resolve("src/main/java/pkg1/Foo.java");
        final Path file2 = repoDir.toPath().resolve("src/main/java/pkg2/Foo.java");
        Files.createDirectories(file1.getParent());
        Files.createDirectories(file2.getParent());
        Files.writeString(file1, "package pkg1;\npublic class Foo {}\n", StandardCharsets.UTF_8);
        Files.writeString(file2, "package pkg2;\npublic class Foo {}\n", StandardCharsets.UTF_8);

        final File baseXml = folder.newFile("base.xml");
        final File patchXml = folder.newFile("patch.xml");
        Files.writeString(baseXml.toPath(),
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <checkstyle version="10.0">
                  <file name="%s">
                    <error line="1" column="1" severity="warning" message="old &lt;v&gt;"
                           source="%s"/>
                  </file>
                  <file name="%s">
                    <error line="1" column="1" severity="warning" message="same base" source="%s"/>
                  </file>
                </checkstyle>
                """.formatted(file1, CHECK_SRC, file2, CHECK_SRC),
                StandardCharsets.UTF_8);
        Files.writeString(patchXml.toPath(),
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <checkstyle version="10.0">
                  <file name="%s">
                    <error line="1" column="1" severity="warning" message="new &lt;v&gt;"
                           source="%s"/>
                  </file>
                  <file name="%s">
                    <error line="1" column="1" severity="warning" message="same base" source="%s"/>
                  </file>
                </checkstyle>
                """.formatted(file1, CHECK_SRC, file2, CHECK_SRC),
                StandardCharsets.UTF_8);

        final File diffOut = folder.newFolder("diff-out");
        Main.main("--baseReport", baseXml.getAbsolutePath(),
                "--patchReport", patchXml.getAbsolutePath(),
                "--refFiles", repoDir.getAbsolutePath(),
                "--output", diffOut.getAbsolutePath());
        final String diffHtml = Files.readString(diffOut.toPath().resolve("index.html"),
                StandardCharsets.UTF_8);
        Assert.assertTrue(diffHtml.contains("<span class=\"msg-diff-del\">old</span> &lt;v&gt;"));
        Assert.assertTrue(diffHtml.contains("<span class=\"msg-diff-add\">new</span> &lt;v&gt;"));
        Assert.assertTrue(diffHtml.contains("href = \"#A1\""));
        Assert.assertTrue(diffHtml.contains("href = \"#A2\""));
        Assert.assertTrue(diffHtml.contains("1 file with differences"));
        Assert.assertTrue(diffHtml.contains("2 changes in violations"));
        Assert.assertTrue(diffHtml.contains("xref" + File.separator + "src" + File.separator
                + "main" + File.separator + "java" + File.separator + "pkg1" + File.separator
                + "Foo.java.html#L1"));
        Assert.assertFalse(diffHtml.contains("pkg2" + File.separator + "Foo.java"));

        final File singleOut = folder.newFolder("single-out");
        Main.main("--patchReport", patchXml.getAbsolutePath(),
                "--refFiles", repoDir.getAbsolutePath(),
                "--output", singleOut.getAbsolutePath());
        final String singleHtml = Files.readString(singleOut.toPath().resolve("index.html"),
                StandardCharsets.UTF_8);
        Assert.assertFalse(singleHtml.contains(DEL_CLASS));
        Assert.assertFalse(singleHtml.contains(ADD_CLASS));
    }

}
