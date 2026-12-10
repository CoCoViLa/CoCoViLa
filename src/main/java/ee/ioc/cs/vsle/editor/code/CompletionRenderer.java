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
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.image.BufferedImage;

import javax.swing.DebugGraphics;
import javax.swing.JList;
import javax.swing.ListCellRenderer;

import org.fife.rsta.ac.java.JavaCellRenderer;
import org.fife.rsta.ac.java.JavaSourceCompletion;
import org.fife.ui.autocomplete.CompletionCellRenderer;

/**
 * Draws the rows of the completion popup in the editor's font: a Java completion as RSTA's
 * language support draws it, with its signature, type and class; the others as
 * {@link CompletionCellRenderer} does, as "name : type" or "name - kind".
 */
final class CompletionRenderer implements ListCellRenderer<Object> {

    private final CompletionCellRenderer others = new CompletionCellRenderer();
    private final JavaRow java = new JavaRow();

    /** Sets the font of the rows. */
    void setDisplayFont( Font font ) {
        others.setDisplayFont( font );
        java.font = font;
    }

    @Override
    public Component getListCellRendererComponent( JList<?> list, Object value, int index, boolean selected,
            boolean hasFocus ) {
        if ( value instanceof JavaSourceCompletion ) {
            return java.getListCellRendererComponent( list, value, index, selected, hasFocus );
        }
        return others.getListCellRendererComponent( list, value, index, selected, hasFocus );
    }

    /**
     * The language support's row for Java completions. It paints its text itself, with a
     * placeholder as its text, so its preferred width is measured here: the popup takes the
     * width of its rows.
     */
    static final class JavaRow extends JavaCellRenderer {

        /** The width the language support leaves for the icon, and the gap after it. */
        private static final int TEXT_X = 18 + 2;

        private Font font;
        private JavaSourceCompletion completion;
        private final Graphics canvas = new BufferedImage( 1, 1, BufferedImage.TYPE_INT_ARGB ).createGraphics();

        @Override
        public Component getListCellRendererComponent( JList<?> list, Object value, int index, boolean selected,
                boolean hasFocus ) {
            super.getListCellRendererComponent( list, value, index, selected, hasFocus );
            if ( font != null ) {
                setFont( font );
            }
            completion = (JavaSourceCompletion) value;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize(); // the height of a row
            if ( completion != null ) {
                TextEnd end = new TextEnd( canvas, getFontMetrics( getFont() ) );
                completion.rendererText( end, TEXT_X, 0, false );
                size.width = end.right + getInsets().right;
            }
            return size;
        }
    }

    /** Draws nothing, and keeps where the text drawn on it ends. */
    static final class TextEnd extends DebugGraphics {

        private final FontMetrics metrics;
        int right;

        TextEnd( Graphics canvas, FontMetrics metrics ) {
            super( canvas );
            this.metrics = metrics;
        }

        @Override
        public FontMetrics getFontMetrics() {
            return metrics;
        }

        @Override
        public void drawString( String text, int x, int y ) {
            right = Math.max( right, x + metrics.stringWidth( text ) );
        }

        @Override
        public void drawLine( int x1, int y1, int x2, int y2 ) {
            // a line through the name of what is deprecated
        }
    }
}
