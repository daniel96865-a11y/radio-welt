package fm.welle.radio;

import java.util.ArrayList;
import java.util.List;

/**
 * Reine Logik für das TV-Raster (keine Android-Klassen, damit sie sich ohne Gerät testen lässt).
 *
 * Die Inhaltsliste ({@code items}) enthält Überschriften (String) und auswählbare Einträge
 * (Station, NamedCount). Das Raster gruppiert die Einträge je Abschnitt in Zeilen mit
 * {@code columns} Kacheln. Der Fokus ist ein Index in {@code items}; das Raster sagt, wohin
 * er bei Pfeiltasten wandert oder ob er das Raster verlässt.
 */
final class TvGrid {
    static final int EXIT = -1;

    /** Eine Bildschirmzeile: entweder eine Überschrift oder bis zu {@code columns} Kacheln. */
    static final class Row {
        final int header;   // Index der Überschrift in items, sonst -1
        final int start;    // Index der ersten Kachel, sonst -1
        final int count;    // Anzahl Kacheln
        Row(int header, int start, int count) { this.header = header; this.start = start; this.count = count; }
        boolean isHeader() { return header >= 0; }
    }

    final int columns;
    final int itemCount;
    private final List<Row> rows = new ArrayList<>();
    private final int[] rowOfItem;

    TvGrid(List<?> items, int columns) {
        this.columns = Math.max(1, columns);
        this.itemCount = items.size();
        this.rowOfItem = new int[itemCount];
        int i = 0;
        while (i < itemCount) {
            if (items.get(i) instanceof String) {
                rowOfItem[i] = rows.size();
                rows.add(new Row(i, -1, 0));
                i++;
                continue;
            }
            int end = i;
            while (end < itemCount && end - i < this.columns && !(items.get(end) instanceof String)) end++;
            for (int k = i; k < end; k++) rowOfItem[k] = rows.size();
            rows.add(new Row(-1, i, end - i));
            i = end;
        }
    }

    /** Anzahl Spalten, die mit mindestens {@code minTilePx} Breite plus Abstand nebeneinander passen. */
    static int columnsFor(int availablePx, int minTilePx, int gapPx) {
        if (availablePx <= 0 || minTilePx <= 0) return 3;
        return Math.max(2, (availablePx + gapPx) / (minTilePx + gapPx));
    }

    int rowCount() { return rows.size(); }

    Row row(int displayRow) { return rows.get(displayRow); }

    /** Bildschirmzeile des Eintrags (bei Überschriften deren Zeile). */
    int displayRowOf(int item) {
        if (item < 0 || item >= itemCount) return -1;
        return rowOfItem[item];
    }

    int columnOf(int item) {
        int r = displayRowOf(item);
        if (r < 0 || rows.get(r).isHeader()) return 0;
        return item - rows.get(r).start;
    }

    boolean selectable(int item, List<?> items) {
        return item >= 0 && item < itemCount && !(items.get(item) instanceof String);
    }

    /** Erster auswählbarer Eintrag ab {@code from} (vorwärts), danach rückwärts; -1 wenn keiner. */
    int nearestSelectable(int from, List<?> items) {
        if (itemCount == 0) return -1;
        int start = Math.max(0, Math.min(from, itemCount - 1));
        for (int i = start; i < itemCount; i++) if (!(items.get(i) instanceof String)) return i;
        for (int i = start; i >= 0; i--) if (!(items.get(i) instanceof String)) return i;
        return -1;
    }

    /** Nächste Kachelzeile über/unter {@code displayRow} (Überschriften werden übersprungen), sonst -1. */
    private int tileRow(int displayRow, int step) {
        for (int r = displayRow + step; r >= 0 && r < rows.size(); r += step) {
            if (!rows.get(r).isHeader()) return r;
        }
        return -1;
    }

    /** Eintrag in der Zeile über {@code item} in Spalte {@code col} (am Ende gekappt) oder {@link #EXIT}. */
    int up(int item, int col) { return vertical(item, col, -1); }

    int down(int item, int col) { return vertical(item, col, 1); }

    private int vertical(int item, int col, int step) {
        int r = displayRowOf(item);
        if (r < 0) return EXIT;
        int target = tileRow(r, step);
        if (target < 0) return EXIT;
        Row row = rows.get(target);
        return row.start + Math.min(Math.max(col, 0), row.count - 1);
    }

    /** Eintrag links (gleiche Zeile) oder {@link #EXIT} in der ersten Spalte. */
    int left(int item) {
        return columnOf(item) > 0 ? item - 1 : EXIT;
    }

    /** Eintrag rechts (gleiche Zeile) oder {@link #EXIT} am Zeilenende. */
    int right(int item) {
        int r = displayRowOf(item);
        if (r < 0) return EXIT;
        Row row = rows.get(r);
        return item - row.start + 1 < row.count ? item + 1 : EXIT;
    }
}
