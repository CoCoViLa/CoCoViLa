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

import java.awt.event.ActionEvent;

import javax.swing.Action;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextAreaEditorKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import ee.ioc.cs.vsle.editor.RuntimeProperties;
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
}
