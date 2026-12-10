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

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.geom.Rectangle2D;

import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JWindow;
import javax.swing.ListCellRenderer;
import javax.swing.ListModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.CompletionProvider;
import org.fife.ui.autocomplete.Util;

/**
 * Completion with a popup as large as what it lists. AutoComplete's own popup is 350 by 200
 * pixels whatever it shows, with both scroll bars always there to make room for a size grip.
 * This one fits the widest row and up to {@link #MAX_ROWS} rows, has a vertical scroll bar
 * only when there are more, no size grip, and lists the names in the editor's font.
 * <p>
 * AutoComplete keeps its popup to itself, so it is found among the windows the editor's
 * window owns, by the provider of what it lists, and fitted each time it is refreshed.
 */
class FittedAutoCompletion extends AutoCompletion {

    /** The most rows shown without scrolling. */
    static final int MAX_ROWS = 10;

    /** Pixels left after the widest row, so that it does not run into the edge or the scroll bar. */
    static final int ROW_END_SPACE = 6;

    /**
     * From how many rows AutoComplete's list stops measuring them all and takes the width of
     * the first (its FastListUI), so that the widest has to be measured here.
     */
    private static final int ESTIMATED_FROM = 200;

    /** The most rows measured: each is HTML, and takes a fraction of a millisecond. */
    private static final int MEASURED_AT_MOST = 500;

    /** The narrowest the list gets, in columns of the editor's font. */
    private static final int MIN_COLUMNS = 12;

    /** The gap AutoComplete leaves between the caret line and its popup. */
    private static final int GAP = 1;

    FittedAutoCompletion( CompletionProvider provider ) {
        super( provider );
    }

    @Override
    protected int refreshPopupWindow() {
        JTextComponent text = getTextComponent();
        if ( text != null && getListCellRenderer() instanceof CompletionRenderer renderer ) {
            renderer.setDisplayFont( text.getFont() );
        }
        boolean wasVisible = isPopupVisible();
        int line = super.refreshPopupWindow();
        if ( text != null && isPopupVisible() ) {
            JWindow popup = findPopup( text );
            if ( popup != null ) {
                fit( popup, text, wasVisible );
            }
        }
        return line;
    }

    /** The popup window of this completion, if it is showing. */
    private JWindow findPopup( JTextComponent text ) {
        Window owner = SwingUtilities.getWindowAncestor( text );
        if ( owner == null ) {
            return null;
        }
        for ( Window window : owner.getOwnedWindows() ) {
            if ( window instanceof JWindow && window.isVisible() ) {
                JList<?> list = listOf( scrollPaneOf( (JWindow) window ) );
                ListModel<?> model = list == null ? null : list.getModel();
                if ( model != null && model.getSize() > 0 && model.getElementAt( 0 ) instanceof Completion first
                        && isOwn( first ) ) {
                    return (JWindow) window;
                }
            }
        }
        return null;
    }

    /** Whether the completion is from this completion's provider: its own, or one it passes on. */
    private boolean isOwn( Completion completion ) {
        CompletionProvider provider = getCompletionProvider();
        return completion.getProvider() == provider
                || provider instanceof CodeCompletionProvider code && code.provides( completion );
    }

    private static JScrollPane scrollPaneOf( JWindow window ) {
        Container content = window.getContentPane();
        for ( Component child : content.getComponents() ) {
            if ( child instanceof JScrollPane ) {
                return (JScrollPane) child;
            }
        }
        return null;
    }

    private static JList<?> listOf( JScrollPane scrollPane ) {
        if ( scrollPane != null && scrollPane.getViewport().getView() instanceof JList ) {
            return (JList<?>) scrollPane.getViewport().getView();
        }
        return null;
    }

    /**
     * Sizes the popup to its list and places it next to the caret line: below it, or above it
     * where there is no room below. A popup that was showing above stays there while it fits,
     * so that it does not jump from side to side as the list gets shorter and longer. Where
     * neither side has room, it takes the larger and shows as many rows as fit there.
     */
    private static void fit( JWindow popup, JTextComponent text, boolean wasVisible ) {
        JScrollPane scrollPane = scrollPaneOf( popup );
        Rectangle caret = caretOnScreen( text );
        if ( scrollPane == null || caret == null ) {
            return;
        }
        Insets insets = popup.getInsets();
        if ( popup.getContentPane() instanceof JComponent ) {
            Insets content = ( (JComponent) popup.getContentPane() ).getInsets();
            insets = new Insets( insets.top + content.top, insets.left + content.left,
                    insets.bottom + content.bottom, insets.right + content.right );
        }
        Rectangle screen = Util.getScreenBoundsForPoint( caret.x, caret.y );
        int minWidth = MIN_COLUMNS * text.getFontMetrics( text.getFont() ).charWidth( 'm' );
        int maxWidth = screen.width / 2 - insets.left - insets.right;
        JList<?> list = listOf( scrollPane );
        Dimension size = fit( scrollPane, list, minWidth, maxWidth, MAX_ROWS );
        int height = size.height + insets.top + insets.bottom;

        int roomBelow = screen.y + screen.height - ( caret.y + caret.height + GAP );
        int roomAbove = caret.y - GAP - screen.y;
        boolean wasAbove = wasVisible && popup.getY() < caret.y;
        boolean above = height > roomBelow && ( height <= roomAbove || roomAbove > roomBelow )
                || wasAbove && height <= roomAbove;
        int room = above ? roomAbove : roomBelow;
        Rectangle row = list.getCellBounds( 0, 0 );
        if ( height > room && row != null && row.height > 0 ) {
            int rows = list.getVisibleRowCount() - ( height - room + row.height - 1 ) / row.height;
            size = fit( scrollPane, list, minWidth, maxWidth, Math.max( 1, rows ) );
            height = size.height + insets.top + insets.bottom;
        }
        int width = size.width + insets.left + insets.right;
        int y = above ? caret.y - GAP - height : caret.y + caret.height + GAP;
        int x = wasVisible ? popup.getX() : caret.x;
        x = Math.max( screen.x, Math.min( x, screen.x + screen.width - width ) );
        Rectangle bounds = new Rectangle( x, y, width, height );
        if ( !bounds.equals( popup.getBounds() ) ) {
            popup.setBounds( bounds );
            popup.validate();
        }
    }

    /**
     * Makes the scroll pane show its list with no scroll bar, or only a vertical one when there
     * are more than {@code maxRows} rows, and no corner, and returns the size that takes. Rows
     * wider than {@code maxWidth} allows scroll across instead.
     *
     * @param minWidth the narrowest the list is shown
     * @param maxWidth the widest the scroll pane gets
     * @param maxRows the most rows shown without scrolling
     */
    static Dimension fit( JScrollPane scrollPane, JList<?> list, int minWidth, int maxWidth, int maxRows ) {
        scrollPane.setVerticalScrollBarPolicy( ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED );
        scrollPane.setCorner( ScrollPaneConstants.LOWER_RIGHT_CORNER, null );
        scrollPane.setCorner( ScrollPaneConstants.LOWER_LEFT_CORNER, null );
        int rows = list.getModel().getSize();
        list.setVisibleRowCount( Math.max( 1, Math.min( rows, maxRows ) ) );
        int rowsHeight = list.getPreferredScrollableViewportSize().height;

        list.setPreferredSize( null ); // the width set below was for other rows
        int widest = widestRow( list );
        if ( widest > list.getPreferredSize().width ) {
            // the list took the width of its first row: as wide as the widest, it scrolls to it
            list.setPreferredSize( new Dimension( widest, list.getPreferredSize().height ) );
        }

        Insets insets = scrollPane.getInsets();
        int width = Math.max( widest + ROW_END_SPACE, minWidth ) + insets.left + insets.right;
        int height = rowsHeight + insets.top + insets.bottom;
        Border viewportBorder = scrollPane.getViewportBorder();
        if ( viewportBorder != null ) {
            Insets border = viewportBorder.getBorderInsets( scrollPane );
            width += border.left + border.right;
            height += border.top + border.bottom;
        }
        if ( rows > maxRows ) {
            width += scrollPane.getVerticalScrollBar().getPreferredSize().width;
        }
        if ( width > maxWidth ) {
            scrollPane.setHorizontalScrollBarPolicy( ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED );
            width = maxWidth;
            height += scrollPane.getHorizontalScrollBar().getPreferredSize().height;
        } else {
            scrollPane.setHorizontalScrollBarPolicy( ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER );
        }
        return new Dimension( width, height );
    }

    /**
     * The width of the widest row. The list measures them all when there are not many; when
     * there are, it takes the width of the first, which would leave longer ones cut off, so
     * they are measured here with its renderer, up to {@link #MEASURED_AT_MOST} of them.
     */
    @SuppressWarnings( { "unchecked", "rawtypes" } )
    private static int widestRow( JList<?> list ) {
        ListModel<?> model = list.getModel();
        if ( model.getSize() < ESTIMATED_FROM ) {
            return list.getPreferredSize().width;
        }
        ListCellRenderer renderer = list.getCellRenderer();
        int widest = 0;
        for ( int i = 0; i < Math.min( model.getSize(), MEASURED_AT_MOST ); i++ ) {
            Component row = renderer.getListCellRendererComponent( list, model.getElementAt( i ), i, false, false );
            widest = Math.max( widest, row.getPreferredSize().width );
        }
        Insets insets = list.getInsets();
        return widest + insets.left + insets.right;
    }

    private static Rectangle caretOnScreen( JTextComponent text ) {
        try {
            Rectangle2D r = text.modelToView2D( text.getCaretPosition() );
            if ( r == null ) {
                return null;
            }
            Point p = new Point( (int) r.getX(), (int) r.getY() );
            SwingUtilities.convertPointToScreen( p, text );
            return new Rectangle( p.x, p.y, (int) r.getWidth(), (int) r.getHeight() );
        } catch ( BadLocationException e ) {
            return null;
        }
    }
}
