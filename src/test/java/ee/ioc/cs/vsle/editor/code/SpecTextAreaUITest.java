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

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ee.ioc.cs.vsle.editor.RuntimeProperties;
import ee.ioc.cs.vsle.editor.code.CodeEditor.Content;

/**
 * Each test works on the event thread, as the editor does: the text area's document lexes its
 * lines with a single token maker, which the editor's own work on that thread uses too.
 */
public class SpecTextAreaUITest {

    private static final String CODE = String.join( "\n",
            "class A {",                    // 0
            "    /*@",                      // 1
            "    specification A {",        // 2
            "",                             // 3
            "        double x; /* a */",    // 4
            "    }",                        // 5
            "    @*/",                      // 6
            "",                             // 7
            "    int a; /*@ x = 1; @*/",    // 8
            "    /*@ y = 2; @*/",           // 9
            "    /* not /*@ a spec */",     // 10
            "    String s = \"/*@\";",      // 11
            "}",                            // 12
            "" );
    private static final List<Integer> SPECIFICATION_LINES = List.of( 1, 2, 3, 4, 5, 6, 9 );

    private boolean highlighting;
    private CodeEditor editor;

    @BeforeEach
    public void highlight() {
        highlighting = RuntimeProperties.isSyntaxHighlightingOn();
        RuntimeProperties.setSyntaxHighlightingOn( true );
    }

    @AfterEach
    public void restore() throws Exception {
        if ( editor != null ) {
            SwingUtilities.invokeAndWait( editor::dispose );
        }
        RuntimeProperties.setSyntaxHighlightingOn( highlighting );
    }

    private interface Check {
        void run() throws Exception;
    }

    private static void onEventThread( Check check ) throws Exception {
        Exception[] failure = new Exception[1];
        Error[] error = new Error[1];
        SwingUtilities.invokeAndWait( () -> {
            try {
                check.run();
            } catch ( Exception e ) {
                failure[0] = e;
            } catch ( Error e ) {
                error[0] = e;
            }
        } );
        if ( error[0] != null ) {
            throw error[0];
        }
        if ( failure[0] != null ) {
            throw failure[0];
        }
    }

    private RSyntaxTextArea area( Content content ) {
        editor = new CodeEditor( content, null );
        RSyntaxTextArea area = editor.getTextArea();
        // laid out as in a window, wider and higher than the text, so that all of it is visible
        JComponent component = editor.getComponent();
        component.setSize( 1200, area.getLineHeight() * 20 );
        layOut( component );
        // the caret ends on the empty last line, which the checks leave out: the current line,
        // whose place the text area takes as the caret moves, so after the layout
        area.setText( CODE );
        assertEquals( CODE.length(), area.getCaretPosition() );
        return area;
    }

    private static void layOut( Container container ) {
        container.doLayout();
        for ( Component child : container.getComponents() ) {
            if ( child instanceof Container inner ) {
                layOut( inner );
            }
        }
    }

    @Test
    public void linesThatAreAllSpecification() throws Exception {
        onEventThread( () -> {
            RSyntaxTextArea area = area( Content.JAVA );
            List<Integer> lines = new ArrayList<>();
            for ( int line = 0; line < area.getLineCount(); line++ ) {
                if ( SpecTextAreaUI.isSpecificationLine( area, line ) ) {
                    lines.add( line );
                }
            }
            assertEquals( SPECIFICATION_LINES, lines );
        } );
    }

    /** The background spans the width of a specification's lines, the empty ones and the indentation too. */
    @Test
    public void theBackgroundSpansTheWholeLine() throws Exception {
        onEventThread( () -> {
            RSyntaxTextArea area = area( Content.JAVA );
            Color band = area.getSecondaryLanguageBackground( SpecTokenMaker.SPEC_LANGUAGE );
            BufferedImage image = paint( area );
            for ( int line = 0; line < area.getLineCount() - 1; line++ ) {
                Color expected = SPECIFICATION_LINES.contains( line ) ? band : area.getBackground();
                assertEquals( expected, colorAt( image, area, line, area.getWidth() - 2 ), "the end of line " + line );
                String text = CODE.split( "\n", -1 )[line];
                if ( text.isEmpty() || text.startsWith( " " ) ) { // before the text
                    assertEquals( expected, colorAt( image, area, line, 1 ), "the start of line " + line );
                }
            }
        } );
    }

    /** The current line is highlighted over it, between the words too. */
    @Test
    public void theCurrentLineIsHighlightedOverIt() throws Exception {
        onEventThread( () -> {
            RSyntaxTextArea area = area( Content.JAVA );
            area.setCaretPosition( area.getLineStartOffset( 3 ) );
            assertEquals( area.getCurrentLineHighlightColor(), colorAt( paint( area ), area, 3, area.getWidth() - 2 ) );

            area.setCaretPosition( area.getLineStartOffset( 2 ) );
            assertEquals( area.getCurrentLineHighlightColor(),
                    colorAt( paint( area ), area, 2, xOfSpace( area, "specification A" ) ) );
        } );
    }

    /** On a line that also holds Java code, the background is behind the text of the specification only. */
    @Test
    public void aLineWithJavaHasItBehindTheSpecification() throws Exception {
        onEventThread( () -> {
            RSyntaxTextArea area = area( Content.JAVA );
            Color band = area.getSecondaryLanguageBackground( SpecTokenMaker.SPEC_LANGUAGE );
            BufferedImage image = paint( area );
            assertEquals( band, colorAt( image, area, 8, xOfSpace( area, "x = 1" ) ), "the specification" );
            assertEquals( area.getBackground(), colorAt( image, area, 8, xOfSpace( area, "int a" ) ), "the Java code" );
            assertEquals( area.getBackground(), colorAt( image, area, 8, area.getWidth() - 2 ), "after the text" );
        } );
    }

    @Test
    public void linesOfAFoldedBlockAreNotPainted() throws Exception {
        onEventThread( () -> {
            RSyntaxTextArea area = area( Content.JAVA );
            area.getFoldManager().reparse();
            area.getFoldManager().getFoldForLine( 2 ).setCollapsed( true );
            Color band = area.getSecondaryLanguageBackground( SpecTokenMaker.SPEC_LANGUAGE );
            BufferedImage image = paint( area );
            int visible = 0;
            for ( int line = 0; line < area.getLineCount() - 1; line++ ) {
                if ( area.yForLine( line ) < 0 ) {
                    continue;
                }
                visible++;
                Color expected = SPECIFICATION_LINES.contains( line ) ? band : area.getBackground();
                assertEquals( expected, colorAt( image, area, line, area.getWidth() - 2 ), "the end of line " + line );
            }
            assertEquals( area.getLineCount() - 1 - 3, visible, "the lines of the fold are hidden" );
        } );
    }

    /** Statements are all specification: a background would tell nothing. */
    @Test
    public void statementsHaveNone() throws Exception {
        onEventThread( () -> {
            RSyntaxTextArea area = area( Content.SPEC_STATEMENTS );
            BufferedImage image = paint( area );
            for ( int line = 0; line < area.getLineCount() - 1; line++ ) {
                assertEquals( area.getBackground(), colorAt( image, area, line, area.getWidth() - 2 ), "line " + line );
            }
        } );
    }

    /** The x of a pixel in the space between the words of the text: no glyph is there. */
    private static int xOfSpace( RSyntaxTextArea area, String words ) throws BadLocationException {
        int space = CODE.indexOf( words ) + words.indexOf( ' ' );
        Rectangle2D start = area.modelToView2D( space );
        Rectangle2D end = area.modelToView2D( space + 1 );
        return (int) ( start.getX() + end.getX() ) / 2;
    }

    private static BufferedImage paint( RSyntaxTextArea area ) {
        BufferedImage image = new BufferedImage( area.getWidth(), area.getHeight(), BufferedImage.TYPE_INT_RGB );
        Graphics2D g = image.createGraphics();
        g.setClip( 0, 0, area.getWidth(), area.getHeight() );
        // the text area's own paint needs the screen's graphics, which a test has none of
        area.getUI().update( g, area );
        g.dispose();
        return image;
    }

    private static Color colorAt( BufferedImage image, RSyntaxTextArea area, int line, int x ) throws BadLocationException {
        return new Color( image.getRGB( x, area.yForLine( line ) + area.getLineHeight() / 2 ) );
    }
}
