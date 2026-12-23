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


import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the latest release of CoCoViLa on GitHub and downloads its installer
 * for this system. The workflow {@code release.yml} makes the releases.
 */
final class Updates {

    static final URI RELEASES = URI.create( "https://github.com/CoCoViLa/CoCoViLa/releases/" );

    /** Lines of a SHA-256 in hex and the name of an installer. */
    static final String CHECKSUMS = "SHA256SUMS";

    private static final Duration INTERVAL = Duration.ofDays( 1 );
    private static final Duration TIMEOUT = Duration.ofSeconds( 20 );

    record Version( int major, int minor, int patch ) implements Comparable<Version> {

        private static final Pattern FORMAT = Pattern.compile( "(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})" );

        /**
         * @return empty if it is not three numbers, as in releases before 1.0.0
         */
        static Optional<Version> parse( String text ) {
            Matcher m = FORMAT.matcher( text == null ? "" : text );
            return m.matches()
                    ? Optional.of( new Version( Integer.parseInt( m.group( 1 ) ), Integer.parseInt( m.group( 2 ) ),
                            Integer.parseInt( m.group( 3 ) ) ) )
                    : Optional.empty();
        }

        @Override
        public int compareTo( Version other ) {
            return Comparator.comparingInt( Version::major ).thenComparingInt( Version::minor )
                    .thenComparingInt( Version::patch ).compare( this, other );
        }

        @Override
        public String toString() {
            return major + "." + minor + "." + patch;
        }
    }

    private Updates() {
    }

    /**
     * @return the version that was installed; empty when CoCoViLa runs from a
     *         jar or an IDE
     */
    static Optional<Version> installed() {
        return Version.parse( System.getProperty( "jpackage.app-version" ) );
    }

    /**
     * @param lastCheck when the last check succeeded, null if none did
     */
    static boolean isDue( Instant lastCheck, Instant now ) {
        // a clock that was set back must not stop the checks
        return lastCheck == null || lastCheck.isAfter( now ) || !lastCheck.plus( INTERVAL ).isAfter( now );
    }

    /**
     * @return the version of the latest release, empty if there is none with
     *         installers
     */
    static Optional<Version> latest( URI releases ) throws IOException, InterruptedException {
        // GitHub redirects to the release's page, .../releases/tag/1.0.0
        HttpResponse<Void> response = get( releases.resolve( "latest" ), HttpClient.Redirect.NEVER,
                BodyHandlers.discarding() );
        if ( response.statusCode() / 100 != 3 ) {
            throw new IOException( "The server answered HTTP " + response.statusCode() );
        }
        String location = response.headers().firstValue( "Location" ).orElse( "" );
        return Version.parse( location.substring( location.lastIndexOf( '/' ) + 1 ) );
    }

    static URI page( URI releases, Version version ) {
        return releases.resolve( "tag/" + version );
    }

    /**
     * @return the installer's name, as package.sh gives it; empty if there is
     *         none for the system
     */
    static Optional<String> installerName( Version version, String osName, String osArch ) {
        String os = osName.toLowerCase( Locale.ROOT );
        String arch = switch ( osArch ) {
            case "amd64", "x86_64" -> "x64";
            case "aarch64" -> "arm64";
            default -> "";
        };
        String system = os.startsWith( "mac" ) ? "macos" : os.startsWith( "windows" ) ? "windows" : os;
        String type = switch ( system + "-" + arch ) {
            case "macos-x64", "macos-arm64" -> "dmg";
            case "windows-x64" -> "msi";
            case "linux-x64" -> "deb";
            default -> null;
        };
        return Optional.ofNullable( type )
                .map( t -> "CoCoViLa-" + version + "-" + system + "-" + arch + "." + t );
    }

    /**
     * Downloads the installer into a new temporary folder and compares it
     * with the release's checksum. An interrupt stops it.
     *
     * @param percent told how much has arrived
     */
    static Path download( URI releases, Version version, String installer, IntConsumer percent )
            throws IOException, InterruptedException {
        URI files = releases.resolve( "download/" + version + "/" );
        String checksum = checksum( ok( get( files.resolve( CHECKSUMS ), HttpClient.Redirect.NORMAL,
                BodyHandlers.ofString() ) ).body(), installer );

        HttpResponse<InputStream> response = get( files.resolve( installer ), HttpClient.Redirect.NORMAL,
                BodyHandlers.ofInputStream() );
        Path folder = null;
        Path file = null;
        boolean complete = false;
        try ( InputStream in = response.body() ) {
            ok( response );
            folder = Files.createTempDirectory( "cocovila-update" );
            file = folder.resolve( installer );
            long size = response.headers().firstValueAsLong( "Content-Length" ).orElse( 0 );
            if ( !copy( in, file, size, percent ).equals( checksum ) ) {
                throw new IOException( "The file that arrived is not the one that was released" );
            }
            complete = true;
            return file;
        } finally {
            if ( !complete && folder != null ) {
                Files.deleteIfExists( file );
                Files.deleteIfExists( folder );
            }
        }
    }

    /**
     * @return the command that opens the installer; empty on Linux, where
     *         installing needs a terminal
     */
    static Optional<List<String>> openCommand( Path installer ) {
        String name = installer.getFileName().toString();
        if ( name.endsWith( ".msi" ) ) {
            return Optional.of( List.of( "msiexec", "/i", installer.toString() ) );
        }
        if ( name.endsWith( ".dmg" ) ) {
            return Optional.of( List.of( "open", installer.toString() ) );
        }
        return Optional.empty();
    }

    private static String copy( InputStream in, Path file, long size, IntConsumer percent )
            throws IOException, InterruptedException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance( "SHA-256" );
        } catch ( NoSuchAlgorithmException e ) {
            throw new IllegalStateException( e ); // every Java has it
        }
        try ( OutputStream out = Files.newOutputStream( file ) ) {
            byte[] buffer = new byte[1 << 16];
            long received = 0;
            for ( int n; ( n = in.read( buffer ) ) >= 0; ) {
                if ( Thread.interrupted() ) {
                    throw new InterruptedException();
                }
                out.write( buffer, 0, n );
                digest.update( buffer, 0, n );
                received += n;
                if ( size > 0 ) {
                    percent.accept( (int) Math.min( 100, received * 100 / size ) );
                }
            }
        }
        return HexFormat.of().formatHex( digest.digest() );
    }

    private static String checksum( String checksums, String installer ) throws IOException {
        return checksums.lines()
                .map( line -> line.strip().split( "\\s+\\*?", 2 ) )
                .filter( line -> line.length == 2 && line[ 1 ].equals( installer ) )
                .map( line -> line[ 0 ].toLowerCase( Locale.ROOT ) )
                .findFirst()
                .orElseThrow( () -> new IOException( "The release has no " + installer ) );
    }

    private static <T> HttpResponse<T> get( URI uri, HttpClient.Redirect redirect, BodyHandler<T> body )
            throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder().connectTimeout( TIMEOUT ).followRedirects( redirect ).build();
        // the timeout is for the answer to begin, not for the whole download
        return client.send( HttpRequest.newBuilder( uri ).timeout( TIMEOUT ).build(), body );
    }

    private static <T> HttpResponse<T> ok( HttpResponse<T> response ) throws IOException {
        if ( response.statusCode() != 200 ) {
            throw new IOException( "The server answered HTTP " + response.statusCode() );
        }
        return response;
    }
}
