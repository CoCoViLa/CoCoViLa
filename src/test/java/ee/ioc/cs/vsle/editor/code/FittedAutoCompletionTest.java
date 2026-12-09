package ee.ioc.cs.vsle.editor.code;

/*-
 * #%L
 * CoCoViLa
 * %%
 * Copyright (C) 2003 - 2017 Institute of Cybernetics at Tallinn University of Technology
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;

import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;

import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.CompletionCellRenderer;
import org.fife.ui.autocomplete.DefaultCompletionProvider;
import org.fife.ui.autocomplete.VariableCompletion;
import org.junit.jupiter.api.Test;

/** The completion popup is as large as what it lists. */
public class FittedAutoCompletionTest {

    private static final int MIN_WIDTH = 40;

    /** A list in a scroll pane as AutoComplete makes it: both scroll bars always, and a size grip. */
    private static JScrollPane popupOf( JList<Completion> list ) {
        JScrollPane scrollPane = new JScrollPane( list, ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_ALWAYS );
        scrollPane.setCorner( ScrollPaneConstants.LOWER_RIGHT_CORNER, new JPanel() );
        return scrollPane;
    }

    private static JList<Completion> listOf( int rows ) {
        DefaultCompletionProvider provider = new DefaultCompletionProvider();
        Completion[] items = new Completion[rows];
        items[0] = new VariableCompletion( provider, "length", "int" );
        for ( int i = 1; i < rows; i++ ) {
            items[i] = new BasicCompletion( provider, "a_rather_long_name_" + i, "type" );
        }
        JList<Completion> list = new JList<>( items );
        list.setCellRenderer( new CompletionCellRenderer() );
        return list;
    }

    /** Lays the scroll pane out at its fitted size and checks that the whole width of the list shows. */
    private static void layOut( JScrollPane scrollPane, Dimension size, JList<?> list ) {
        scrollPane.setSize( size );
        scrollPane.doLayout();
        assertFalse( scrollPane.getHorizontalScrollBar().isVisible(), "no horizontal scroll bar" );
        assertNull( scrollPane.getCorner( ScrollPaneConstants.LOWER_RIGHT_CORNER ), "no size grip" );
        assertTrue( scrollPane.getViewport().getExtentSize().width >= list.getPreferredSize().width + FittedAutoCompletion.ROW_END_SPACE,
                "the rows fit across, with space after the widest" );
    }

    @Test
    public void aSingleItemTakesOneRow() {
        JList<Completion> list = listOf( 1 );
        JScrollPane scrollPane = popupOf( list );
        Dimension size = FittedAutoCompletion.fit( scrollPane, list, MIN_WIDTH, Integer.MAX_VALUE, FittedAutoCompletion.MAX_ROWS );

        layOut( scrollPane, size, list );
        assertFalse( scrollPane.getVerticalScrollBar().isVisible(), "no vertical scroll bar" );
        assertEquals( list.getCellBounds( 0, 0 ).height, scrollPane.getViewport().getExtentSize().height );
        assertEquals( Math.max( list.getPreferredSize().width + FittedAutoCompletion.ROW_END_SPACE, MIN_WIDTH ),
                scrollPane.getViewport().getExtentSize().width );
    }

    @Test
    public void aShortNameTakesTheLeastWidth() {
        JList<Completion> list = listOf( 1 );
        JScrollPane scrollPane = popupOf( list );
        int minWidth = list.getPreferredSize().width + 50;
        Dimension size = FittedAutoCompletion.fit( scrollPane, list, minWidth, Integer.MAX_VALUE, FittedAutoCompletion.MAX_ROWS );

        layOut( scrollPane, size, list );
        assertEquals( minWidth, scrollPane.getViewport().getExtentSize().width );
    }

    /** Past the widest the popup gets, a row is not cut off: the list scrolls across. */
    @Test
    public void rowsWiderThanThePopupScrollAcross() {
        JList<Completion> list = listOf( 3 );
        JScrollPane scrollPane = popupOf( list );
        int maxWidth = list.getPreferredSize().width / 2;
        Dimension size = FittedAutoCompletion.fit( scrollPane, list, MIN_WIDTH, maxWidth, FittedAutoCompletion.MAX_ROWS );

        assertEquals( maxWidth, size.width );
        scrollPane.setSize( size );
        scrollPane.doLayout();
        assertTrue( scrollPane.getHorizontalScrollBar().isVisible(), "a horizontal scroll bar" );
        assertFalse( scrollPane.getVerticalScrollBar().isVisible(), "no vertical scroll bar" );
        assertEquals( 3 * list.getCellBounds( 0, 0 ).height, scrollPane.getViewport().getExtentSize().height,
                "the scroll bar takes no row" );
    }

    /** Where the screen has room for fewer rows, the rest scroll. */
    @Test
    public void fewerRowsScrollVertically() {
        JList<Completion> list = listOf( 5 );
        JScrollPane scrollPane = popupOf( list );
        Dimension size = FittedAutoCompletion.fit( scrollPane, list, MIN_WIDTH, Integer.MAX_VALUE, 3 );

        layOut( scrollPane, size, list );
        assertTrue( scrollPane.getVerticalScrollBar().isVisible(), "a vertical scroll bar" );
        assertEquals( 3 * list.getCellBounds( 0, 0 ).height, scrollPane.getViewport().getExtentSize().height );
    }

    @Test
    public void moreItemsThanFitScrollVertically() {
        int rows = FittedAutoCompletion.MAX_ROWS + 5;
        JList<Completion> list = listOf( rows );
        JScrollPane scrollPane = popupOf( list );
        Dimension size = FittedAutoCompletion.fit( scrollPane, list, MIN_WIDTH, Integer.MAX_VALUE, FittedAutoCompletion.MAX_ROWS );

        layOut( scrollPane, size, list );
        assertTrue( scrollPane.getVerticalScrollBar().isVisible(), "a vertical scroll bar" );
        assertEquals( FittedAutoCompletion.MAX_ROWS * list.getCellBounds( 0, 0 ).height,
                scrollPane.getViewport().getExtentSize().height );
    }
}
