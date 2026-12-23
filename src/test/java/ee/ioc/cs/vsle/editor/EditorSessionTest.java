package ee.ioc.cs.vsle.editor;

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


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.editor.Session.State;

/**
 * Closing the Scheme Editor and starting it again. Needs a display, so it is
 * skipped in headless builds.
 */
@Timeout( 60 ) // a dialog would block the event thread
class EditorSessionTest {

    @TempDir
    Path temp;

    private File packageFile;
    private File schemeFile;
    private Session session;
    private Editor editor;

    private interface Task {
        void run() throws Exception;
    }

    @BeforeAll
    static void needsADisplay() {
        assumeFalse( GraphicsEnvironment.isHeadless(), "needs a display" );
    }

    @BeforeEach
    void start() throws Exception {
        Path calc = Files.createDirectory( temp.resolve( "calc" ) );
        try ( var files = Files.list( Path.of( "src/test/resources/packages/calc" ) ) ) {
            for ( Path file : files.toList() ) {
                Files.copy( file, calc.resolve( file.getFileName() ) );
            }
        }
        packageFile = calc.resolve( "calc.xml" ).toFile();
        schemeFile = calc.resolve( "pipeline.syn" ).toFile();

        onEventThread( () -> {
            session = Session.open( temp.resolve( "settings" ) ).orElseThrow();
            editor = Editor.createWindow();
            assertEquals( List.of(), editor.restoreSession( session, new State( List.of(), -1 ) ) );
        } );
    }

    @AfterEach
    void close() throws Exception {
        onEventThread( () -> {
            session.close();
            editor.dispose();
        } );
    }

    private static void onEventThread( Task task ) throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait( () -> {
            try {
                task.run();
            } catch ( Throwable e ) {
                failure.set( e );
            }
        } );
        if ( failure.get() instanceof Error e ) {
            throw e;
        } else if ( failure.get() instanceof Exception e ) {
            throw e;
        }
    }

    /** Saves the session and opens it in a new window. */
    private List<Path> restart() throws Exception {
        editor.saveSession();
        return openAgain();
    }

    private List<Path> openAgain() {
        session.close();
        editor.dispose();
        session = Session.open( temp.resolve( "settings" ) ).orElseThrow();
        editor = Editor.createWindow();
        return editor.restoreSession( session, session.load().orElseThrow() );
    }

    private Canvas openTab() {
        editor.openNewCanvasWithPackage( packageFile );
        return editor.getCurrentCanvas();
    }

    private List<Path> unsavedCopies() throws Exception {
        Path folder = temp.resolve( "settings" ).resolve( Session.UNSAVED_FOLDER );
        if ( !Files.exists( folder ) ) {
            return List.of();
        }
        try ( var files = Files.list( folder ) ) {
            return files.toList();
        }
    }

    @Test
    void theTabsComeBackWithTheirSchemesAndViews() throws Exception {
        onEventThread( () -> {
            Canvas first = openTab();
            first.loadScheme( schemeFile );
            first.setScale( 1.5f );
            first.setGridVisible( false );
            first.setCtrlPanelVisible( true );
            first.setDrawPorts( false );
            first.showObjectNames( true );
            Canvas second = openTab();
            second.setScale( 1f );
            second.setGridVisible( true );
            second.setCtrlPanelVisible( false );
            editor.tabbedPane.setSelectedIndex( 0 );

            assertEquals( List.of(), restart() );

            Canvas tab = editor.getCurrentCanvas();
            assertEquals( schemeFile.getPath(), tab.getLastScheme() );
            assertEquals( 2, tab.getObjectList().size() );
            assertEquals( "pipeline - Calc - " + Editor.WINDOW_TITLE, editor.getTitle() );
            assertEquals( 1.5f, tab.getScale() );
            assertFalse( tab.isGridVisible() );
            assertTrue( tab.isCtrlPanelVisible() );
            assertFalse( tab.isDrawPorts() );
            assertTrue( tab.isShowObjectNames() );
            assertFalse( tab.getObjectList().get( 0 ).isDrawPorts() );
            assertFalse( tab.hasUnsavedChanges() );

            editor.tabbedPane.setSelectedIndex( 1 );
            tab = editor.getCurrentCanvas();
            assertNull( tab.getLastScheme() );
            assertTrue( tab.getObjectList().isEmpty() );
            assertEquals( 1f, tab.getScale() );
            assertTrue( tab.isGridVisible() );
            assertFalse( tab.isCtrlPanelVisible() );
            assertEquals( List.of(), unsavedCopies() );
        } );
    }

    @Test
    void unsavedChangesComeBackAndTheFileStaysAsItWas() throws Exception {
        byte[] onDisk = Files.readAllBytes( schemeFile.toPath() );
        onEventThread( () -> {
            Canvas tab = openTab();
            tab.loadScheme( schemeFile );
            assertEquals( "Exit Application?", editor.exitQuestion() );
            tab.getObjectList().get( 0 ).setX( 77 ); // no undoable edit
            assertEquals( "Exit Application?\n\nUnsaved changes are kept for the next start:\n    pipeline",
                    editor.exitQuestion() );

            // also when it is closed again without saving
            for ( int i = 0; i < 2; i++ ) {
                assertEquals( List.of(), restart() );
                tab = editor.getCurrentCanvas();
                assertEquals( 77, tab.getObjectList().get( 0 ).getX() );
                assertEquals( schemeFile.getPath(), tab.getLastScheme() );
                assertTrue( tab.hasUnsavedChanges() );
                assertEquals( 1, unsavedCopies().size() );
            }
            assertArrayEquals( onDisk, Files.readAllBytes( schemeFile.toPath() ) );

            tab.saveScheme( schemeFile );
            assertFalse( tab.hasUnsavedChanges() );
            restart();
            assertEquals( 77, editor.getCurrentCanvas().getObjectList().get( 0 ).getX() );
            assertFalse( editor.getCurrentCanvas().hasUnsavedChanges() );
            assertEquals( List.of(), unsavedCopies() );
        } );
    }

    @Test
    void aSchemeThatWasNeverSavedComesBack() throws Exception {
        onEventThread( () -> {
            Canvas tab = openTab();
            tab.loadScheme( schemeFile );
            tab.setLastScheme( null );

            assertEquals( List.of(), restart() );

            tab = editor.getCurrentCanvas();
            assertNull( tab.getLastScheme() );
            assertEquals( 2, tab.getObjectList().size() );
            assertTrue( tab.hasUnsavedChanges() );
            tab.newScheme();
            assertFalse( tab.hasUnsavedChanges() );
        } );
    }

    @Test
    void unsavedChangesOfAMissingPackageAreKept() throws Exception {
        onEventThread( () -> {
            Canvas tab = openTab();
            tab.loadScheme( schemeFile );
            tab.getObjectList().get( 0 ).setX( 77 );
            editor.saveSession();
            Files.delete( packageFile.toPath() );

            List<Path> notOpened = openAgain();
            assertEquals( unsavedCopies(), notOpened );
            assertEquals( 1, notOpened.size() );
            assertNull( editor.getCurrentCanvas() );

            // reported once, and the copy stays for good
            assertEquals( List.of(), restart() );
            assertEquals( notOpened, unsavedCopies() );
        } );
    }

    @Test
    void aSchemeFileThatIsGoneLeavesAnEmptyTab() throws Exception {
        onEventThread( () -> {
            openTab().loadScheme( schemeFile );
            editor.saveSession();
            Files.delete( schemeFile.toPath() );

            assertEquals( List.of(), openAgain() );
            assertNull( editor.getCurrentCanvas().getLastScheme() );
            assertFalse( editor.getCurrentCanvas().hasUnsavedChanges() );
        } );
    }

    @Test
    void aTabInItsOwnWindowComesBackAsATab() throws Exception {
        onEventThread( () -> {
            openTab().loadScheme( schemeFile );
            openTab();
            editor.tabbedPane.detach( 0 );

            assertEquals( List.of(), restart() );
            assertEquals( 2, editor.tabbedPane.getTabCount() );
            editor.tabbedPane.setSelectedIndex( 1 );
            assertEquals( schemeFile.getPath(), editor.getCurrentCanvas().getLastScheme() );
        } );
    }

    @Test
    void aSchemeClosedInItsOwnWindowIsNotSaved() throws Exception {
        onEventThread( () -> {
            Canvas closed = openTab();
            openTab();
            JFrame window = editor.tabbedPane.detach( 0 );
            window.setVisible( true );
            closed.getScheme().close();
            assertFalse( window.isDisplayable() );

            restart();
            assertEquals( 1, editor.tabbedPane.getTabCount() );
        } );
    }

    @Test
    void aSchemeFileOpensWithThePackageBesideIt() throws Exception {
        onEventThread( () -> {
            editor.showScheme( schemeFile );
            assertEquals( 2, editor.getCurrentCanvas().getObjectList().size() );
            assertEquals( packageFile.getPath(), editor.getCurrentCanvas().getPackage().getPath() );

            openTab();
            editor.showScheme( schemeFile );
            assertEquals( 2, editor.tabbedPane.getTabCount() );
            assertEquals( schemeFile.getPath(), editor.getCurrentCanvas().getLastScheme() );
        } );
    }

    @Test
    void aSchemeFileAwayFromItsPackageNeedsThePackageOpen() throws Exception {
        File away = temp.resolve( "away.syn" ).toFile();
        Files.copy( schemeFile.toPath(), away.toPath() );
        onEventThread( () -> {
            assertThrows( IOException.class, () -> editor.showScheme( away ) );
            assertNull( editor.getCurrentCanvas() );

            openTab();
            editor.showScheme( away );
            assertEquals( away.getPath(), editor.getCurrentCanvas().getLastScheme() );
        } );
    }

    @Test
    void theZoomBoxShowsTheTabsZoom() throws Exception {
        onEventThread( () -> {
            Canvas tab = openTab();
            tab.setScale( 2f );
            restart();
            assertEquals( 2f, editor.getCurrentCanvas().palette.getInitialZoom() );
        } );
    }
}
