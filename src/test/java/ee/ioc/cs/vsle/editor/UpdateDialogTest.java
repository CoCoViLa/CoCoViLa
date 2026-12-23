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


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import ee.ioc.cs.vsle.editor.Updates.Version;

/**
 * The dialog that offers a newer release. Needs a display, so it is skipped
 * in headless builds.
 */
@Timeout( 30 )
class UpdateDialogTest {

    private static final Optional<Version> INSTALLED = Optional.of( new Version( 1, 0, 0 ) );
    private static final Version NEWER = new Version( 1, 2, 0 );
    private static final String INSTALLER = Updates.installerName( NEWER, System.getProperty( "os.name" ),
            System.getProperty( "os.arch" ) ).orElse( "" );

    private FakeReleases releases;
    private UpdateDialog dialog;

    @BeforeAll
    static void needsADisplay() {
        assumeFalse( GraphicsEnvironment.isHeadless(), "needs a display" );
        assumeFalse( INSTALLER.isEmpty(), "needs a system with an installer" );
    }

    @AfterEach
    void close() throws Exception {
        if ( dialog != null ) {
            onEventThread( () -> {
                dialog.dispose();
                return null;
            } );
        }
        if ( releases != null ) {
            releases.close();
        }
    }

    @Test
    void aNewerVersionIsDownloaded() throws Exception {
        open( "1.2.0" );
        releases.addInstaller( "1.2.0", INSTALLER, new byte[9], new byte[9] );
        check( INSTALLED );
        waitUntil( () -> dialog.actionButton.isVisible() );
        assertEquals( "CoCoViLa 1.2.0 is available. You have 1.0.0.", text() );
        assertEquals( "Download", onEventThread( () -> dialog.actionButton.getText() ) );
        picture( "available" );

        click();
        waitUntil( () -> dialog.actionButton.isVisible() && !dialog.actionButton.getText().equals( "Download" ) );
        picture( "downloaded" );
        if ( INSTALLER.endsWith( ".deb" ) ) {
            String command = onEventThread( () -> dialog.command.getText() );
            assertTrue( command.startsWith( "sudo apt install /" ), command );
            Path file = Path.of( command.substring( command.indexOf( '/' ) ) );
            assertEquals( 9, Files.size( file ) );
            Files.delete( file );
            Files.delete( file.getParent() );
        } else {
            assertEquals( "Quit and Install", onEventThread( () -> dialog.actionButton.getText() ) );
        }
    }

    @Test
    void theLatestVersionIsNotOfferedAgain() throws Exception {
        open( "1.0.0" );
        check( INSTALLED );
        waitUntil( () -> dialog.message.getText().startsWith( "You have" ) );
        assertEquals( "You have the latest version, 1.0.0.", text() );
        assertFalse( onEventThread( () -> dialog.actionButton.isVisible() || dialog.skipButton.isVisible() ) );
        picture( "latest" );
    }

    @Test
    void aCopyThatWasNotInstalledIsNotUpdated() throws Exception {
        open( "1.2.0" );
        check( Optional.empty() );
        waitUntil( () -> dialog.pageButton.isVisible() );
        assertFalse( onEventThread( () -> dialog.actionButton.isVisible() || dialog.skipButton.isVisible() ) );
        picture( "jar" );
    }

    @Test
    void aFailedDownloadCanBeRetried() throws Exception {
        open( "1.2.0" );
        releases.addInstaller( "1.2.0", INSTALLER, new byte[9], new byte[8] );
        check( INSTALLED );
        waitUntil( () -> dialog.actionButton.isVisible() );
        click();
        waitUntil( () -> dialog.actionButton.isVisible() && dialog.actionButton.getText().equals( "Retry" ) );
        assertTrue( text().startsWith( "The download failed. " ), text() );
        picture( "failed" );
    }

    private void open( String latest ) throws Exception {
        releases = new FakeReleases( latest );
        dialog = onEventThread( () -> {
            UpdateDialog d = new UpdateDialog( null, releases.uri, file -> { } );
            d.setModal( false );
            return d;
        } );
    }

    private void check( Optional<Version> installed ) throws Exception {
        onEventThread( () -> {
            dialog.check( installed );
            dialog.setVisible( true );
            return null;
        } );
    }

    private void click() throws Exception {
        onEventThread( () -> {
            dialog.actionButton.doClick();
            return null;
        } );
    }

    private String text() throws Exception {
        return onEventThread( () -> dialog.message.getText() );
    }

    private static void waitUntil( Callable<Boolean> condition ) throws Exception {
        while ( !onEventThread( condition ) ) {
            Thread.sleep( 20 );
        }
    }

    private static <T> T onEventThread( Callable<T> task ) throws Exception {
        FutureTask<T> future = new FutureTask<>( task );
        SwingUtilities.invokeAndWait( future );
        return future.get();
    }

    /** With -Dcocovila.pictures=DIR, keeps a picture of the dialog there. */
    private void picture( String name ) throws Exception {
        String dir = System.getProperty( "cocovila.pictures" );
        if ( dir == null ) {
            return;
        }
        onEventThread( () -> {
            BufferedImage image = new BufferedImage( dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB );
            dialog.paint( image.getGraphics() );
            return ImageIO.write( image, "png", new File( dir, name + ".png" ) );
        } );
    }
}
