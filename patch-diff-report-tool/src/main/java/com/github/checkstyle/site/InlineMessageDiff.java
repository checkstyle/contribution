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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jgit.diff.Edit;
import org.eclipse.jgit.diff.EditList;
import org.eclipse.jgit.diff.MyersDiff;
import org.eclipse.jgit.diff.Sequence;
import org.eclipse.jgit.diff.SequenceComparator;
import org.thymeleaf.util.StringUtils;

import com.github.checkstyle.data.CheckstyleRecord;
import com.github.checkstyle.parser.CheckstyleReportsParser;

/**
 * Formats per-file residual Checkstyle violation messages with GitHub-style
 * inline diff highlights when exactly one base record and one patch record
 * share the same full source, line, column, and severity.
 */
public final class InlineMessageDiff {

    /**
     * Maximum combined code-point length of the differing middle slice
     * allowed for inline character diffing.
     */
    private static final int MAX_MIDDLE_SUM = 2048;

    /**
     * Opening HTML span for deleted message segments on base rows.
     */
    private static final String DEL_OPEN = "<span class=\"msg-diff-del\">";

    /**
     * Opening HTML span for inserted message segments on patch rows.
     */
    private static final String ADD_OPEN = "<span class=\"msg-diff-add\">";

    /**
     * Closing HTML span tag.
     */
    private static final String SPAN_CLOSE = "</span>";

    /**
     * HTML line break matching {@link CheckstyleRecord#getMessageHtml()}.
     */
    private static final String HTML_BREAK = "<br />\n";

    /**
     * Private constructor for utility class.
     */
    private InlineMessageDiff() {
    }

    /**
     * Formats messages for a single file's residual records in the exact same
     * order as {@code records}. Leaves unmatched, ambiguous, one-sided, and
     * unsafe comparisons as plain escaped HTML.
     *
     * @param records residual records for a single original file entry.
     * @return list of safe HTML message strings aligned by index with {@code records}.
     */
    public static List<String> formatMessages(List<CheckstyleRecord> records) {
        final List<String> result = new ArrayList<>(records.size());
        for (CheckstyleRecord record : records) {
            result.add(record.getMessageHtml());
        }

        final Map<GroupKey, GroupSlot> groups = collectGroups(records);
        for (GroupSlot slot : groups.values()) {
            if (slot.isUniqueMessagePair()) {
                final CheckstyleRecord baseRecord = records.get(slot.basePosition);
                final CheckstyleRecord patchRecord = records.get(slot.patchPosition);
                final String[] highlighted = highlightPair(
                        baseRecord.getMessage(), patchRecord.getMessage());
                if (highlighted != null) {
                    result.set(slot.basePosition, highlighted[0]);
                    result.set(slot.patchPosition, highlighted[1]);
                }
            }
        }
        return result;
    }

    /**
     * Groups records by full source, line, column, and severity.
     *
     * @param records per-file residual records.
     * @return map from group key to positional counts and indices.
     */
    private static Map<GroupKey, GroupSlot> collectGroups(List<CheckstyleRecord> records) {
        final Map<GroupKey, GroupSlot> groups = new HashMap<>();
        for (int idx = 0; idx < records.size(); idx++) {
            final CheckstyleRecord record = records.get(idx);
            final GroupKey key = new GroupKey(
                    record.getSource(),
                    record.getLine(),
                    record.getColumn(),
                    record.getSeverity());
            groups.computeIfAbsent(key, ignored -> new GroupSlot())
                    .add(record.getIndex(), idx);
        }
        return groups;
    }

    /**
     * Computes safe inline-highlighted HTML for a pair of differing raw messages.
     *
     * @param baseMessage raw base violation message.
     * @param patchMessage raw patch violation message.
     * @return two-element array {@code [baseHtml, patchHtml]}, or {@code null}
     *         if inline diffing is unsafe or skipped.
     */
    private static String[] highlightPair(String baseMessage, String patchMessage) {
        final String[] result;
        if (baseMessage == null || patchMessage == null || baseMessage.equals(patchMessage)) {
            result = null;
        }
        else {
            final int[] basePoints = baseMessage.codePoints().toArray();
            final int[] patchPoints = patchMessage.codePoints().toArray();
            final int prefix = commonPrefixLength(basePoints, patchPoints);
            final int suffix = commonSuffixLength(basePoints, patchPoints, prefix);
            final int baseMidEnd = basePoints.length - suffix;
            final int patchMidEnd = patchPoints.length - suffix;
            final int baseMidLen = baseMidEnd - prefix;
            final int patchMidLen = patchMidEnd - prefix;

            if (baseMidLen + patchMidLen > MAX_MIDDLE_SUM) {
                result = null;
            }
            else if (baseMidLen == 0 || patchMidLen == 0) {
                result = buildSimpleInsertOrDelete(
                        basePoints, patchPoints, prefix, baseMidEnd, patchMidEnd);
            }
            else {
                result = buildMyersHighlightedPair(
                        basePoints, patchPoints, prefix, baseMidEnd, patchMidEnd);
            }
        }
        return result;
    }

    /**
     * Builds HTML for pure insertion or pure deletion without running Myers diff.
     *
     * @param basePoints base code points.
     * @param patchPoints patch code points.
     * @param prefix shared prefix length.
     * @param baseMidEnd exclusive end of base middle slice.
     * @param patchMidEnd exclusive end of patch middle slice.
     * @return {@code [baseHtml, patchHtml]}.
     */
    private static String[] buildSimpleInsertOrDelete(
            int[] basePoints,
            int[] patchPoints,
            int prefix,
            int baseMidEnd,
            int patchMidEnd) {
        final StringBuilder baseHtml = new StringBuilder();
        final StringBuilder patchHtml = new StringBuilder();
        appendSegment(baseHtml, basePoints, 0, prefix, null);
        appendSegment(baseHtml, basePoints, prefix, baseMidEnd, DEL_OPEN);
        appendSegment(baseHtml, basePoints, baseMidEnd, basePoints.length, null);

        appendSegment(patchHtml, patchPoints, 0, prefix, null);
        appendSegment(patchHtml, patchPoints, prefix, patchMidEnd, ADD_OPEN);
        appendSegment(patchHtml, patchPoints, patchMidEnd, patchPoints.length, null);
        return new String[] {baseHtml.toString(), patchHtml.toString()};
    }

    /**
     * Runs JGit's linear-space Myers diff on the trimmed middle code-point slices.
     *
     * @param basePoints base code points.
     * @param patchPoints patch code points.
     * @param prefix shared prefix length.
     * @param baseMidEnd exclusive end of base middle slice.
     * @param patchMidEnd exclusive end of patch middle slice.
     * @return {@code [baseHtml, patchHtml]}, or {@code null} if edit ranges are invalid.
     */
    private static String[] buildMyersHighlightedPair(
            int[] basePoints,
            int[] patchPoints,
            int prefix,
            int baseMidEnd,
            int patchMidEnd) {
        final CodePointSequence baseSeq = new CodePointSequence(basePoints, prefix, baseMidEnd);
        final CodePointSequence patchSeq = new CodePointSequence(patchPoints, prefix, patchMidEnd);
        final EditList edits = MyersDiff.INSTANCE.diff(
                CodePointComparator.INSTANCE, baseSeq, patchSeq);

        String[] result = null;
        if (areEditsValid(edits, baseSeq.size(), patchSeq.size())) {
            final StringBuilder baseHtml = new StringBuilder();
            final StringBuilder patchHtml = new StringBuilder();
            appendSegment(baseHtml, basePoints, 0, prefix, null);
            appendSegment(patchHtml, patchPoints, 0, prefix, null);

            int baseCursor = 0;
            int patchCursor = 0;
            for (Edit edit : edits) {
                appendSegment(baseHtml, basePoints, prefix + baseCursor,
                        prefix + edit.getBeginA(), null);
                appendSegment(baseHtml, basePoints, prefix + edit.getBeginA(),
                        prefix + edit.getEndA(), DEL_OPEN);
                baseCursor = edit.getEndA();

                appendSegment(patchHtml, patchPoints, prefix + patchCursor,
                        prefix + edit.getBeginB(), null);
                appendSegment(patchHtml, patchPoints, prefix + edit.getBeginB(),
                        prefix + edit.getEndB(), ADD_OPEN);
                patchCursor = edit.getEndB();
            }

            appendSegment(baseHtml, basePoints, prefix + baseCursor, basePoints.length, null);
            appendSegment(patchHtml, patchPoints, prefix + patchCursor, patchPoints.length, null);
            result = new String[] {baseHtml.toString(), patchHtml.toString()};
        }
        return result;
    }

    /**
     * Validates that edit coordinates are sorted, non-overlapping, and in bounds.
     *
     * @param edits JGit edit list.
     * @param baseLen length of base middle sequence.
     * @param patchLen length of patch middle sequence.
     * @return {@code true} when all edits are safe to slice.
     */
    private static boolean areEditsValid(EditList edits, int baseLen, int patchLen) {
        int lastA = 0;
        int lastB = 0;
        boolean valid = true;
        for (Edit edit : edits) {
            if (edit.getBeginA() < lastA || edit.getEndA() < edit.getBeginA()
                    || edit.getEndA() > baseLen || edit.getBeginB() < lastB
                    || edit.getEndB() < edit.getBeginB() || edit.getEndB() > patchLen) {
                valid = false;
                break;
            }
            lastA = edit.getEndA();
            lastB = edit.getEndB();
        }
        return valid;
    }

    /**
     * Escapes a raw code-point slice once and wraps non-empty line segments in
     * the optional highlight span while keeping {@code <br />\n} outside spans.
     *
     * @param target output buffer.
     * @param codePoints source code points.
     * @param start inclusive start index.
     * @param end exclusive end index.
     * @param openTag opening span tag, or {@code null} for plain text.
     */
    private static void appendSegment(
            StringBuilder target,
            int[] codePoints,
            int start,
            int end,
            String openTag) {
        if (end > start) {
            final String slice = new String(codePoints, start, end - start);
            if (openTag == null) {
                target.append(StringUtils.escapeXml(slice).replace("\n", HTML_BREAK));
            }
            else {
                appendHighlightedLines(target, slice, openTag);
            }
        }
    }

    /**
     * Appends highlighted text line-by-line so line-break markup stays outside spans.
     *
     * @param target output buffer.
     * @param slice raw changed text segment.
     * @param openTag opening highlight span.
     */
    private static void appendHighlightedLines(
            StringBuilder target,
            String slice,
            String openTag) {
        int lineStart = 0;
        int newlineIndex = slice.indexOf('\n');
        while (newlineIndex >= 0) {
            if (newlineIndex > lineStart) {
                target.append(openTag)
                        .append(StringUtils.escapeXml(slice.substring(lineStart, newlineIndex)))
                        .append(SPAN_CLOSE);
            }
            target.append(HTML_BREAK);
            lineStart = newlineIndex + 1;
            newlineIndex = slice.indexOf('\n', lineStart);
        }
        if (lineStart < slice.length()) {
            target.append(openTag)
                    .append(StringUtils.escapeXml(slice.substring(lineStart)))
                    .append(SPAN_CLOSE);
        }
    }

    /**
     * Computes length of shared prefix across two code-point arrays.
     *
     * @param first first array.
     * @param second second array.
     * @return shared prefix length in code points.
     */
    private static int commonPrefixLength(int[] first, int[] second) {
        final int limit = Math.min(first.length, second.length);
        int idx = 0;
        while (idx < limit && first[idx] == second[idx]) {
            idx++;
        }
        return idx;
    }

    /**
     * Computes length of shared suffix across two code-point arrays without overlapping the prefix.
     *
     * @param first first array.
     * @param second second array.
     * @param prefix shared prefix length.
     * @return shared suffix length in code points.
     */
    private static int commonSuffixLength(int[] first, int[] second, int prefix) {
        final int maxSuffix = Math.min(first.length, second.length) - prefix;
        int len = 0;
        while (len < maxSuffix
                && first[first.length - 1 - len] == second[second.length - 1 - len]) {
            len++;
        }
        return len;
    }

    /**
     * Exact grouping key within a single file entry.
     *
     * @param source full check source identifier.
     * @param line line number.
     * @param column column number.
     * @param severity severity string.
     */
    private record GroupKey(String source, int line, int column, String severity) {
    }

    /**
     * Tracks base, patch, and unexpected side counts for a group.
     */
    private static final class GroupSlot {

        /** Number of base records in this group. */
        private int baseCount;

        /** Number of patch records in this group. */
        private int patchCount;

        /** Number of records with any other report index. */
        private int otherCount;

        /** Position of the base record when seen. */
        private int basePosition = -1;

        /** Position of the patch record when seen. */
        private int patchPosition = -1;

        /**
         * Adds a record's report index and list position to this group.
         *
         * @param reportIndex report index constant from {@link CheckstyleReportsParser}.
         * @param position index within the file's record list.
         */
        private void add(int reportIndex, int position) {
            if (reportIndex == CheckstyleReportsParser.BASE_REPORT_INDEX) {
                baseCount++;
                basePosition = position;
            }
            else if (reportIndex == CheckstyleReportsParser.PATCH_REPORT_INDEX) {
                patchCount++;
                patchPosition = position;
            }
            else {
                otherCount++;
            }
        }

        /**
         * Checks whether this group contains exactly one base and one patch record.
         *
         * @return {@code true} if safe to pair by side.
         */
        private boolean isUniqueMessagePair() {
            return baseCount == 1 && patchCount == 1 && otherCount == 0;
        }

    }

    /**
     * Slice view of a Unicode code-point array for JGit diffing.
     */
    private static final class CodePointSequence extends Sequence {

        /** Backing code-point array. */
        private final int[] codePoints;

        /** Inclusive slice offset. */
        private final int offset;

        /** Slice length in code points. */
        private final int length;

        /**
         * Creates a sequence slice.
         *
         * @param codePoints backing array.
         * @param offset inclusive start index.
         * @param end exclusive end index.
         */
        private CodePointSequence(int[] codePoints, int offset, int end) {
            this.codePoints = codePoints;
            this.offset = offset;
            this.length = end - offset;
        }

        @Override
        public int size() {
            return length;
        }

        /**
         * Returns the code point at a slice-relative index.
         *
         * @param index slice-relative index.
         * @return Unicode code point.
         */
        private int codePointAt(int index) {
            return codePoints[offset + index];
        }

    }

    /**
     * JGit comparator over {@link CodePointSequence} instances.
     */
    private static final class CodePointComparator extends SequenceComparator<CodePointSequence> {

        /** Shared singleton instance. */
        private static final CodePointComparator INSTANCE = new CodePointComparator();

        @Override
        public boolean equals(CodePointSequence first, int firstIdx,
                CodePointSequence second, int secondIdx) {
            return first.codePointAt(firstIdx) == second.codePointAt(secondIdx);
        }

        @Override
        public int hash(CodePointSequence seq, int index) {
            return seq.codePointAt(index);
        }

    }

}
