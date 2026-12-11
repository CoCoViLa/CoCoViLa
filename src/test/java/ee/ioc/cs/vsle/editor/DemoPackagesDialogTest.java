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
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

/**
 * The dialog that downloads the demo packages. Needs a display, so it is
 * skipped in headless builds.
 */
@Timeout( 30 )
class DemoPackagesDialogTest {

    @TempDir
    Path home;

    private HttpServer server;
    private DemoPackagesDialog dialog;

    @BeforeAll
    static void needsADisplay() {
        assumeFalse( GraphicsEnvironment.isHeadless(), "needs a display" );
    }

    @AfterEach
    void close() throws Exception {
        if ( dialog != null ) {
            onEventThread( () -> {
                dialog.dispose();
                return null;
            } );
        }
        if ( server != null ) {
            server.stop( 0 );
        }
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

    private URI serve( int status, byte[] body ) throws IOException {
        server = HttpServer.create( new InetSocketAddress( InetAddress.getLoopbackAddress(), 0 ), 0 );
        server.createContext( "/DemoPackages.zip", exchange -> {
            exchange.sendResponseHeaders( status, body.length );
            try ( OutputStream out = exchange.getResponseBody() ) {
                out.write( body );
            }
        } );
        server.start();
        return URI.create( "http://" + server.getAddress().getHostString() + ":"
                + server.getAddress().getPort() + "/DemoPackages.zip" );
    }

    private static byte[] zipWithOnePackage() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try ( ZipOutputStream zip = new ZipOutputStream( bytes ) ) {
            zip.putNextEntry( new ZipEntry( "Dif/Dif.xml" ) );
            zip.write( "<package/>".getBytes( StandardCharsets.UTF_8 ) );
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private DemoPackagesDialog open( boolean firstStart, URI source ) throws Exception {
        dialog = onEventThread( () -> new DemoPackagesDialog( null, firstStart, source ) );
        return dialog;
    }

    private void download( Path folder ) throws Exception {
        onEventThread( () -> {
            dialog.folderField.setText( folder.toString() );
            dialog.downloadButton.doClick();
            return null;
        } );
        while ( onEventThread( () -> dialog.isDownloading() ) ) {
            Thread.sleep( 20 );
        }
    }

    @Test
    public void theFolderIsPackagesInTheWorkFolder() throws Exception {
        open( true, DemoPackages.LATEST );

        assertEquals( Path.of( RuntimeProperties.getWorkFolder(), "packages" ).toString(),
                onEventThread( () -> dialog.folderField.getText() ) );
    }

    @Test
    public void onTheFirstStartItCanBePutOff() throws Exception {
        open( true, DemoPackages.LATEST );
        assertEquals( "Not now", onEventThread( () -> dialog.closeButton.getText() ) );
        assertEquals( "Welcome to CoCoViLa", onEventThread( () -> dialog.getTitle() ) );
        onEventThread( () -> {
            dialog.dispose();
            return null;
        } );

        open( false, DemoPackages.LATEST );
        assertEquals( "Cancel", onEventThread( () -> dialog.closeButton.getText() ) );
        assertEquals( "Download Demo Packages", onEventThread( () -> dialog.getTitle() ) );
    }

    @Test
    public void downloadingUnpacksIntoTheFolderAndOffersToOpenAPackage() throws Exception {
        Path folder = home.resolve( "packages" );
        open( true, serve( 200, zipWithOnePackage() ) );

        download( folder );

        assertEquals( "<package/>", Files.readString( folder.resolve( "Dif/Dif.xml" ) ) );
        assertTrue( onEventThread( () -> dialog.openButton.isVisible() ) );
        assertFalse( onEventThread( () -> dialog.downloadButton.isVisible() ) );
        assertEquals( "Close", onEventThread( () -> dialog.closeButton.getText() ) );
        String status = onEventThread( () -> dialog.status.getText() );
        assertTrue( status.contains( folder.toString() ), status );
        // Package > Load starts there
        assertEquals( folder.toString(), RuntimeProperties.getLastPath() );
    }

    @Test
    public void aFailedDownloadSaysWhyAndCanBeRetried() throws Exception {
        Path folder = home.resolve( "packages" );
        open( true, serve( 404, "Not Found".getBytes( StandardCharsets.UTF_8 ) ) );

        download( folder );

        String status = onEventThread( () -> dialog.status.getText() );
        assertTrue( status.contains( "404" ), status );
        assertEquals( "Retry", onEventThread( () -> dialog.downloadButton.getText() ) );
        assertTrue( onEventThread( () -> dialog.downloadButton.isEnabled() ) );
        assertTrue( onEventThread( () -> dialog.folderField.isEnabled() ) );
        assertFalse( Files.exists( folder ) );
    }

    @Test
    public void withoutAConnectionItSaysToCheckIt() throws Exception {
        int closedPort;
        try ( ServerSocket socket = new ServerSocket( 0, 1, InetAddress.getLoopbackAddress() ) ) {
            closedPort = socket.getLocalPort();
        }
        open( true, URI.create( "http://127.0.0.1:" + closedPort + "/DemoPackages.zip" ) );

        download( home.resolve( "packages" ) );

        String status = onEventThread( () -> dialog.status.getText() );
        assertTrue( status.contains( "internet connection" ), status );
        assertEquals( "Retry", onEventThread( () -> dialog.downloadButton.getText() ) );
    }

    @Test
    public void aLongReasonDoesNotWidenTheDialog() throws Exception {
        Path folder = home.resolve( "a-folder-with-a-long-name-".repeat( 8 ) );
        open( true, serve( 200, zipWithOnePackage() ) );
        int width = onEventThread( () -> dialog.getWidth() );

        download( folder );

        assertEquals( width, (int) onEventThread( () -> dialog.getWidth() ) );
    }

    @Test
    public void escapeClosesIt() throws Exception {
        open( true, DemoPackages.LATEST );
        SwingUtilities.invokeLater( () -> dialog.setVisible( true ) );
        while ( !onEventThread( () -> dialog.isShowing() ) ) {
            Thread.sleep( 20 );
        }

        onEventThread( () -> {
            JRootPane root = dialog.getRootPane();
            Object name = root.getInputMap( JComponent.WHEN_IN_FOCUSED_WINDOW )
                    .get( KeyStroke.getKeyStroke( KeyEvent.VK_ESCAPE, 0 ) );
            root.getActionMap().get( name ).actionPerformed( new ActionEvent( root, ActionEvent.ACTION_PERFORMED, null ) );
            return null;
        } );

        assertFalse( onEventThread( () -> dialog.isDisplayable() ) );
    }

    @Test
    public void aBlankFolderIsNotAccepted() throws Exception {
        open( true, DemoPackages.LATEST );

        onEventThread( () -> {
            dialog.folderField.setText( "  " );
            dialog.downloadButton.doClick();
            return null;
        } );

        assertFalse( onEventThread( () -> dialog.isDownloading() ) );
        String status = onEventThread( () -> dialog.status.getText() );
        assertTrue( status.contains( "folder" ), status );
    }
}
