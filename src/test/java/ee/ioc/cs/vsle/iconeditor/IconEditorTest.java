package ee.ioc.cs.vsle.iconeditor;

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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.awt.event.WindowEvent;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import ee.ioc.cs.vsle.editor.Menu;

/**
 * The Class Editor opened from the Scheme Editor's Tools menu. Needs a
 * display, so it is skipped in headless builds.
 */
@Timeout( 30 ) // a confirmation dialog would block the event thread
class IconEditorTest {

    @BeforeAll
    static void needsADisplay() {
        assumeFalse( GraphicsEnvironment.isHeadless(), "needs a display" );
    }

    @AfterEach
    void close() throws Exception {
        onEventThread( () -> {
            IconEditor.openFromSchemeEditor().dispose();
            return null;
        } );
    }

    private static <T> T onEventThread( Callable<T> task ) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Exception> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait( () -> {
            try {
                result.set( task.call() );
            } catch ( Exception e ) {
                failure.set( e );
            }
        } );
        if ( failure.get() != null ) {
            throw failure.get();
        }
        return result.get();
    }

    @Test
    void closingItHidesTheWindowInsteadOfExiting() throws Exception {
        IconEditor editor = onEventThread( IconEditor::openFromSchemeEditor );
        assertTrue( onEventThread( editor::isVisible ) );

        // a standalone Class Editor would ask and exit the JVM here
        onEventThread( () -> {
            editor.dispatchEvent( new WindowEvent( editor, WindowEvent.WINDOW_CLOSING ) );
            return null;
        } );
        assertFalse( onEventThread( editor::isVisible ) );
    }

    @Test
    void openingItAgainShowsTheSameWindow() throws Exception {
        IconEditor editor = onEventThread( IconEditor::openFromSchemeEditor );
        onEventThread( () -> {
            editor.setVisible( false );
            return null;
        } );

        assertSame( editor, onEventThread( IconEditor::openFromSchemeEditor ) );
        assertTrue( onEventThread( editor::isVisible ) );
    }

    @Test
    void itsFileMenuClosesInsteadOfExiting() throws Exception {
        IconEditor editor = onEventThread( IconEditor::openFromSchemeEditor );
        JMenuItem exit = onEventThread( () -> {
            JMenu file = editor.getJMenuBar().getMenu( 0 );
            for ( int i = 0; i < file.getItemCount(); i++ ) {
                JMenuItem item = file.getItem( i );
                if ( item != null && Menu.EXIT.equals( item.getActionCommand() ) ) {
                    return item;
                }
            }
            return null;
        } );
        assertNotNull( exit );
        assertEquals( Menu.CLOSE, exit.getText() );
    }
}
