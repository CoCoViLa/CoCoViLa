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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.event.ActionEvent;

import javax.swing.Action;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultEditorKit;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextAreaEditorKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import ee.ioc.cs.vsle.editor.RuntimeProperties;
import ee.ioc.cs.vsle.editor.Shortcuts;
import ee.ioc.cs.vsle.editor.code.CodeEditor.Content;

/**
 * The editor without a window: what the text area does with and without highlighting, and
 * the saved state.
 */
public class CodeEditorTest {

    private boolean highlighting;

    @BeforeEach
    public void rememberHighlighting() {
        highlighting = RuntimeProperties.isSyntaxHighlightingOn();
    }

    @AfterEach
    public void restoreHighlighting() {
        RuntimeProperties.setSyntaxHighlightingOn( highlighting );
    }

    @ParameterizedTest( name = "highlighting {0}, {1}" )
    @CsvSource( { "true, JAVA", "true, SPEC_STATEMENTS", "false, JAVA", "false, SPEC_STATEMENTS" } )
    public void ctrlSlashCommentsLinesOutAndBackIn( boolean highlight, Content content ) {
        RuntimeProperties.setSyntaxHighlightingOn( highlight );
        CodeEditor editor = new CodeEditor( content, null );
        RSyntaxTextArea textArea = editor.getTextArea();
        textArea.setText( "double x;\n" );
        textArea.setCaretPosition( 0 );
        Action toggle = textArea.getActionMap().get( RSyntaxTextAreaEditorKit.rstaToggleCommentAction );

        toggle.actionPerformed( new ActionEvent( textArea, ActionEvent.ACTION_PERFORMED, "" ) );
        assertEquals( "//double x;\n", textArea.getText() );
        toggle.actionPerformed( new ActionEvent( textArea, ActionEvent.ACTION_PERFORMED, "" ) );
        assertEquals( "double x;\n", textArea.getText() );
        editor.dispose();
    }

    @Test
    public void modifiedUntilTheTextIsTheSavedTextAgain() {
        CodeEditor editor = new CodeEditor( Content.JAVA, null );
        boolean[] lastEvent = new boolean[1];
        editor.addPropertyChangeListener( CodeEditor.PROPERTY_MODIFIED, e -> lastEvent[0] = (Boolean) e.getNewValue() );
        editor.load( "class A {}" );
        assertFalse( editor.isModified() );

        editor.getTextArea().insert( "x", 0 );
        assertTrue( editor.isModified() );
        assertTrue( lastEvent[0] );

        editor.getTextArea().replaceRange( "", 0, 1 );
        assertFalse( editor.isModified(), "back to the saved text" );
        assertFalse( lastEvent[0] );

        editor.getTextArea().insert( "y", 0 );
        editor.markSaved();
        assertFalse( editor.isModified() );
        editor.dispose();
    }

    /**
     * Enter after an opening brace indents the next line as the text is indented. On the event
     * thread, where the caret follows the edits.
     */
    @Test
    public void enterIndentsWithSpacesOrATabAsTheTextDoes() throws Exception {
        RuntimeProperties.setSyntaxHighlightingOn( true );
        SwingUtilities.invokeAndWait( CodeEditorTest::enterAfterABrace );
    }

    private static void enterAfterABrace() {
        CodeEditor editor = new CodeEditor( Content.JAVA, null );
        RSyntaxTextArea textArea = editor.getTextArea();
        Action enter = textArea.getActionMap().get( DefaultEditorKit.insertBreakAction );

        editor.load( "class A {\n    int x;\n}\n" );
        assertTrue( textArea.getTabsEmulated() );
        textArea.setCaretPosition( "class A {".length() );
        enter.actionPerformed( new ActionEvent( textArea, ActionEvent.ACTION_PERFORMED, "\n" ) );
        assertEquals( "class A {\n    \n    int x;\n}\n", textArea.getText() );

        editor.setText( "class A {\n\tint x;\n}\n" );
        assertFalse( textArea.getTabsEmulated() );
        textArea.setCaretPosition( "class A {".length() );
        enter.actionPerformed( new ActionEvent( textArea, ActionEvent.ACTION_PERFORMED, "\n" ) );
        assertEquals( "class A {\n\t\n\tint x;\n}\n", textArea.getText() );
        editor.dispose();
    }

    /** An object with no extended specification yet has none to load. */
    @Test
    public void loadingNullLoadsNoText() {
        CodeEditor editor = new CodeEditor( Content.SPEC_STATEMENTS, null );
        editor.load( null );
        assertEquals( "", editor.getTextArea().getText() );
        assertFalse( editor.isModified() );
        editor.dispose();
    }

    @Test
    public void correctIndentationChangesTheSelectedLinesAsOneEdit() {
        CodeEditor editor = new CodeEditor( Content.JAVA, null );
        RSyntaxTextArea textArea = editor.getTextArea();
        String text = "class A {\n    void f() {\nx();\n  y();\n  z();\n    }\n}\n";
        editor.load( text );
        int lineTwo = text.indexOf( "x();" );
        textArea.select( lineTwo + 1, text.indexOf( "  z();" ) ); // ends where the line of z() starts

        editor.correctIndentation();
        String corrected = "class A {\n    void f() {\n        x();\n        y();\n  z();\n    }\n}\n";
        assertEquals( corrected, textArea.getText() );
        assertEquals( lineTwo, textArea.getSelectionStart(), "the lines stay selected" );
        assertEquals( corrected.indexOf( "\n  z();" ), textArea.getSelectionEnd() );

        textArea.undoLastAction();
        assertEquals( text, textArea.getText(), "one edit" );

        textArea.select( 0, 0 );
        editor.correctIndentation();
        assertEquals( "class A {\n    void f() {\n        x();\n        y();\n        z();\n    }\n}\n", textArea.getText(),
                "all lines when nothing is selected" );
        editor.dispose();
    }

    @Test
    public void correctIndentationIsOnTheRightClickMenu() {
        CodeEditor editor = new CodeEditor( Content.JAVA, null );
        boolean onMenu = false;
        for ( Component item : editor.getTextArea().getPopupMenu().getComponents() ) {
            onMenu |= item instanceof JMenuItem && ( (JMenuItem) item ).getAction() == editor.getCorrectIndentationAction();
        }
        assertTrue( onMenu );
        editor.dispose();
    }

    /** Cmd on macOS, Ctrl elsewhere: the keys work in the text area and show in the menus. */
    @Test
    public void theCommandsAreOnTheKeysOfTheSystem() {
        CodeEditor editor = new CodeEditor( Content.JAVA, null );
        RSyntaxTextArea textArea = editor.getTextArea();
        Shortcuts keys = Shortcuts.PLATFORM;
        Object[][] commands = { { keys.find, editor.getFindAction() }, { keys.replace, editor.getReplaceAction() },
            { keys.goToLine, editor.getGoToLineAction() },
            { keys.correctIndentation, editor.getCorrectIndentationAction() } };
        for ( Object[] command : commands ) {
            Action action = (Action) command[1];
            assertEquals( command[0], action.getValue( Action.ACCELERATOR_KEY ), (String) action.getValue( Action.NAME ) );
            assertEquals( action, textArea.getActionMap().get( textArea.getInputMap().get( (KeyStroke) command[0] ) ),
                    (String) action.getValue( Action.NAME ) );
        }
        assertEquals( keys.undo, editor.getUndoAction().getValue( Action.ACCELERATOR_KEY ) );
        assertEquals( keys.redo, editor.getRedoAction().getValue( Action.ACCELERATOR_KEY ) );
        editor.dispose();
    }
}
