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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

public class DemoPackagesTest {

    @TempDir
    Path home;

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if ( server != null ) {
            server.stop( 0 );
        }
    }

    /** @param entries names, each followed by its content; a name ending in / is a folder */
    private static byte[] zip( String... entries ) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try ( ZipOutputStream zip = new ZipOutputStream( bytes ) ) {
            for ( int i = 0; i < entries.length; i++ ) {
                zip.putNextEntry( new ZipEntry( entries[i] ) );
                if ( !entries[i].endsWith( "/" ) ) {
                    zip.write( entries[++i].getBytes( UTF_8 ) );
                }
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static List<String> files( Path folder ) throws IOException {
        if ( !Files.exists( folder ) ) {
            return List.of();
        }
        try ( Stream<Path> walk = Files.walk( folder ) ) {
            return walk.filter( Files::isRegularFile )
                    .map( p -> folder.relativize( p ).toString().replace( '\\', '/' ) )
                    .sorted().collect( Collectors.toList() );
        }
    }

    @Test
    public void unpacksThePackagesIntoTheFolder() throws IOException {
        Path folder = home.resolve( "CoCoViLa/packages" );

        DemoPackages.Result result = DemoPackages.unpack( zip(
                "Dif/", "Dif/Dif.xml", "<package/>", "Dif/ex2.syn", "<scheme/>",
                "Kripke/images/k.png", "png" ), folder );

        assertEquals( List.of( "Dif/Dif.xml", "Dif/ex2.syn", "Kripke/images/k.png" ), files( folder ) );
        assertEquals( "<scheme/>", Files.readString( folder.resolve( "Dif/ex2.syn" ) ) );
        assertEquals( new DemoPackages.Result( 3, 0 ), result );
    }

    @Test
    public void filesThatAreThereAreKept() throws IOException {
        Path folder = home.resolve( "packages" );
        Files.createDirectories( folder.resolve( "Dif" ) );
        Files.writeString( folder.resolve( "Dif/ex2.syn" ), "my changes" );

        DemoPackages.Result result = DemoPackages.unpack( zip(
                "Dif/Dif.xml", "<package/>", "Dif/ex2.syn", "<scheme/>" ), folder );

        assertEquals( "my changes", Files.readString( folder.resolve( "Dif/ex2.syn" ) ) );
        assertEquals( "<package/>", Files.readString( folder.resolve( "Dif/Dif.xml" ) ) );
        assertEquals( new DemoPackages.Result( 1, 1 ), result );
    }

    @Test
    public void anEntryOutsideTheFolderIsRefusedBeforeAnythingIsWritten() throws IOException {
        Path folder = home.resolve( "packages" );
        for ( String name : List.of( "../evil.txt", "Dif/../../evil.txt", home.resolve( "evil.txt" ).toString() ) ) {
            byte[] archive = zip( "Dif/Dif.xml", "<package/>", name, "evil" );

            assertThrows( IOException.class, () -> DemoPackages.unpack( archive, folder ), name );

            assertEquals( List.of(), files( folder ), name );
            assertFalse( Files.exists( home.resolve( "evil.txt" ) ), name );
        }
    }

    @Test
    public void anArchiveThatUnpacksTooLargeIsRefused() throws IOException {
        Path folder = home.resolve( "packages" );
        byte[] archive = zip( "a.txt", "0123456789", "b.txt", "0123456789" );

        assertThrows( IOException.class, () -> DemoPackages.unpack( archive, folder, 15 ) );

        assertEquals( List.of(), files( folder ) );
    }

    @Test
    public void somethingElseThanAnArchiveIsRefused() {
        Path folder = home.resolve( "packages" );

        IOException e = assertThrows( IOException.class,
                () -> DemoPackages.unpack( "<html>Not Found</html>".getBytes( UTF_8 ), folder ) );

        assertTrue( e.getMessage().contains( "no files" ), e.getMessage() );
    }

    @Test
    public void noTemporaryFilesAreLeft() throws IOException {
        Path folder = home.resolve( "packages" );

        DemoPackages.unpack( zip( "Dif/Dif.xml", "<package/>", "Dif/ex2.syn", "<scheme/>" ), folder );

        assertEquals( List.of( "Dif/Dif.xml", "Dif/ex2.syn" ), files( folder ) );
    }

    private URI serve( String path, int status, byte[] body, String location ) throws IOException {
        if ( server == null ) {
            server = HttpServer.create( new InetSocketAddress( InetAddress.getLoopbackAddress(), 0 ), 0 );
            server.start();
        }
        server.createContext( path, exchange -> {
            if ( location != null ) {
                exchange.getResponseHeaders().add( "Location", location );
            }
            exchange.sendResponseHeaders( status, body.length == 0 ? -1 : body.length );
            try ( OutputStream out = exchange.getResponseBody() ) {
                out.write( body );
            }
        } );
        return URI.create( "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + path );
    }

    @Test
    public void theLatestReleaseIsDownloadedAndUnpacked() throws Exception {
        // like github.com/.../releases/latest/download/..., which redirects to the asset
        URI asset = serve( "/asset/DemoPackages.zip", 200, zip( "Dif/Dif.xml", "<package/>" ), null );
        URI latest = serve( "/latest/DemoPackages.zip", 302, new byte[0], asset.toString() );
        Path folder = home.resolve( "packages" );

        DemoPackages.Result result = DemoPackages.install( latest, folder );

        assertEquals( List.of( "Dif/Dif.xml" ), files( folder ) );
        assertEquals( new DemoPackages.Result( 1, 0 ), result );
    }

    @Test
    public void aFailedDownloadSaysWhy() throws Exception {
        URI missing = serve( "/missing.zip", 404, "Not Found".getBytes( UTF_8 ), null );
        Path folder = home.resolve( "packages" );

        IOException e = assertThrows( IOException.class, () -> DemoPackages.install( missing, folder ) );

        assertTrue( e.getMessage().contains( "404" ), e.getMessage() );
        assertEquals( List.of(), files( folder ) );
    }

    @Test
    @Timeout( 20 )
    public void aDownloadIsStoppedAtTheLimit() throws Exception {
        if ( server == null ) {
            server = HttpServer.create( new InetSocketAddress( InetAddress.getLoopbackAddress(), 0 ), 0 );
            server.start();
        }
        server.createContext( "/endless.zip", exchange -> {
            exchange.sendResponseHeaders( 200, 0 ); // chunked, no length
            byte[] chunk = new byte[64 * 1024];
            try ( OutputStream out = exchange.getResponseBody() ) {
                while ( true ) {
                    out.write( chunk );
                }
            } catch ( IOException e ) {
                // the client hung up
            }
        } );
        URI endless = URI.create( "http://" + server.getAddress().getHostString() + ":"
                + server.getAddress().getPort() + "/endless.zip" );

        IOException e = assertThrows( IOException.class, () -> DemoPackages.download( endless, 1 << 20 ) );

        assertTrue( e.getMessage().contains( "larger than" ), e.getMessage() );
    }

    @Test
    public void anInterruptedUnpackStopsBeforeTheNextFile() throws IOException {
        Path folder = home.resolve( "packages" );
        byte[] archive = zip( "Dif/Dif.xml", "<package/>", "Dif/ex2.syn", "<scheme/>" );

        Thread.currentThread().interrupt();
        try {
            assertThrows( InterruptedIOException.class, () -> DemoPackages.unpack( archive, folder ) );
        } finally {
            Thread.interrupted();
        }

        assertEquals( List.of(), files( folder ) );
    }

    @Test
    public void theDemoPackagesComeFromTheLatestRelease() {
        assertEquals( "https://github.com/CoCoViLa/DemoPackages/releases/latest/download/DemoPackages.zip",
                DemoPackages.LATEST.toString() );
    }
}
