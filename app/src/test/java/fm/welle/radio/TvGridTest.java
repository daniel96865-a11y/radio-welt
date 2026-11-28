package fm.welle.radio;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Fokus-Logik des TV-Rasters ohne Android: Spalten, Überschriften, Spaltenmerkung, Ausgänge. */
public class TvGridTest {
    // Index: 0 Überschrift (String), 1-5 Sender (Zahlen als Platzhalter), 6 Überschrift, 7-8 Sender
    private static List<Object> items() {
        return new ArrayList<>(Arrays.<Object>asList("A", 11, 12, 13, 14, 15, "B", 21, 22));
    }

    @Test public void groupsStationsPerSectionAndKeepsHeadingsOnTheirOwnRow() {
        TvGrid g = new TvGrid(items(), 4);
        assertEquals(5, g.rowCount());
        assertTrue(g.row(0).isHeader());
        assertEquals(1, g.row(1).start); assertEquals(4, g.row(1).count);
        assertEquals(5, g.row(2).start); assertEquals(1, g.row(2).count);   // Rest der Zeile bleibt leer
        assertTrue(g.row(3).isHeader());
        assertEquals(7, g.row(4).start); assertEquals(2, g.row(4).count);
    }

    @Test public void tilesFillTheWidthWithoutCutOffColumns() {
        // Genau so viele Spalten, wie mit Mindestbreite plus Abstand komplett hineinpassen.
        assertEquals(4, TvGrid.columnsFor(1456, 336, 32));
        assertEquals(4, TvGrid.columnsFor(1456 + 31, 336, 32));
        assertEquals(3, TvGrid.columnsFor(1456 - 1, 336 + 48, 32));
        assertEquals(2, TvGrid.columnsFor(300, 336, 32));
        assertEquals(3, TvGrid.columnsFor(0, 336, 32));
    }

    @Test public void leftAndRightStayInTheRowAndLeaveAtTheEdges() {
        TvGrid g = new TvGrid(items(), 4);
        assertEquals(TvGrid.EXIT, g.left(1));     // erste Spalte -> Menü
        assertEquals(1, g.left(2));
        assertEquals(3, g.right(2));
        assertEquals(TvGrid.EXIT, g.right(4));    // letzte Spalte -> Play/Pause
        assertEquals(TvGrid.EXIT, g.right(5));    // einzelne Kachel in der letzten Zeile
        assertEquals(TvGrid.EXIT, g.left(5));
    }

    @Test public void upAndDownSkipHeadingsAndKeepTheColumn() {
        TvGrid g = new TvGrid(items(), 4);
        assertEquals(5, g.down(1, 0));
        assertEquals(5, g.down(4, 3));                          // Spalte 3 gibt es unten nicht -> letzte Kachel
        assertEquals(7, g.down(5, 0));                          // über die Überschrift hinweg
        assertEquals(8, g.down(5, 1));
        assertEquals(5, g.up(7, 0));
        assertEquals(TvGrid.EXIT, g.up(1, 0));                  // oberste Zeile -> Suche
        assertEquals(TvGrid.EXIT, g.down(8, 1));                // unterste Zeile -> Mini-Player
    }

    @Test public void rememberedColumnSurvivesAShortRow() {
        TvGrid g = new TvGrid(items(), 4);
        int col = g.columnOf(4);                 // Spalte 3
        int down = g.down(4, col);               // kurze Zeile: gekappt
        assertEquals(5, down);
        assertEquals(4, g.up(down, col));        // zurück in die gemerkte Spalte 3
    }

    @Test public void nearestSelectableSkipsHeadingsAndHandlesEmptyLists() {
        List<Object> items = items();
        TvGrid g = new TvGrid(items, 4);
        assertEquals(1, g.nearestSelectable(0, items));
        assertEquals(7, g.nearestSelectable(6, items));
        assertEquals(8, g.nearestSelectable(99, items));
        List<Object> onlyHeading = new ArrayList<Object>(Arrays.<Object>asList("Nur Überschrift"));
        assertEquals(-1, new TvGrid(onlyHeading, 4).nearestSelectable(0, onlyHeading));
        List<Object> empty = new ArrayList<>();
        TvGrid e = new TvGrid(empty, 4);
        assertEquals(0, e.rowCount());
        assertEquals(-1, e.nearestSelectable(0, empty));
    }

    @Test public void sectionsWithoutHeadingStillWork() {
        List<Object> list = new ArrayList<Object>(Arrays.<Object>asList(1, 2, 3, 4, 5));
        TvGrid g = new TvGrid(list, 3);
        assertEquals(2, g.rowCount());
        assertEquals(3, g.down(0, 0));
        assertEquals(4, g.down(1, 1));
        assertEquals(TvGrid.EXIT, g.up(0, 0));
    }
}
