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

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;

import javax.swing.JComponent;
import javax.swing.text.BadLocationException;

import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextAreaUI;
import org.fife.ui.rsyntaxtextarea.Token;

/**
 * The look of the code editor's text area: the background of a specification, the text area's
 * background for its language, spans the whole width of its lines, empty ones too, and not only
 * the text. A line that also holds Java code keeps it behind the text of the specification only,
 * as the text area paints it. The highlight of the current line, selections and marks are
 * painted over it.
 */
class SpecTextAreaUI extends RSyntaxTextAreaUI {

    SpecTextAreaUI( JComponent textArea ) {
        super( textArea );
    }

    @Override
    protected void paintLineHighlights( Graphics g ) {
        paintSpecifications( g );
        super.paintLineHighlights( g );
    }

    private void paintSpecifications( Graphics g ) {
        RSyntaxTextArea area = (RSyntaxTextArea) textArea;
        Color background = area.getSecondaryLanguageBackground( SpecTokenMaker.SPEC_LANGUAGE );
        if ( background == null || !area.getHighlightSecondaryLanguages() ) {
            return;
        }
        Rectangle clip = g.getClipBounds() != null ? g.getClipBounds() : area.getVisibleRect();
        g.setColor( background );
        try {
            int first = area.getLineOfOffset( area.viewToModel2D( new Point( 0, clip.y ) ) );
            int last = area.getLineOfOffset( area.viewToModel2D( new Point( 0, clip.y + clip.height ) ) );
            for ( int line = first; line <= last; line++ ) {
                int y = area.yForLine( line );
                // -1 for a line in a folded block
                if ( y >= 0 && isSpecificationLine( area, line ) ) {
                    g.fillRect( 0, y, area.getWidth(), height( area, line, y ) );
                }
            }
        } catch ( BadLocationException e ) {
            // the lines are those of the document painted
        }
    }

    /** The height of a line, which may wrap. */
    private static int height( RSyntaxTextArea area, int line, int y ) throws BadLocationException {
        if ( !area.getLineWrap() ) {
            return area.getLineHeight();
        }
        int end = Math.min( area.getLineEndOffset( line ) - 1, area.getDocument().getLength() );
        Rectangle2D lastRow = area.modelToView2D( Math.max( end, area.getLineStartOffset( line ) ) );
        return (int) ( lastRow.getY() + lastRow.getHeight() ) - y;
    }

    /**
     * Whether the line is all specification: it holds no Java code other than spaces, and
     * text of a specification or none, inside one.
     */
    static boolean isSpecificationLine( RSyntaxTextArea area, int line ) {
        boolean specification = false;
        for ( Token token = area.getTokenListForLine( line ); token != null && token.isPaintable();
                token = token.getNextToken() ) {
            if ( token.getLanguageIndex() == SpecTokenMaker.SPEC_LANGUAGE ) {
                specification = true;
            } else if ( !token.isWhitespace() ) {
                return false;
            }
        }
        if ( specification ) {
            return true;
        }
        RSyntaxDocument document = (RSyntaxDocument) area.getDocument();
        return line > 0 && SpecTokenMaker.isInSpecification( document.getLastTokenTypeOnLine( line - 1 ) )
                && SpecTokenMaker.isInSpecification( document.getLastTokenTypeOnLine( line ) );
    }
}
