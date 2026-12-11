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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodySubscriber;
import java.net.http.HttpResponse.BodySubscribers;
import java.nio.ByteBuffer;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Downloads the demo packages, published as the latest release of
 * github.com/CoCoViLa/DemoPackages, and unpacks them into a folder.
 */
final class DemoPackages {

    private static final Logger logger = LoggerFactory.getLogger( DemoPackages.class );

    /** Where GitHub serves the zip of the latest release. */
    static final URI LATEST = URI.create(
            "https://github.com/CoCoViLa/DemoPackages/releases/latest/download/DemoPackages.zip" );

    private static final long MAX_DOWNLOAD = 64L << 20;
    private static final long MAX_UNPACKED = 256L << 20;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds( 20 );
    private static final long DOWNLOAD_TIMEOUT_SECONDS = 120;

    /**
     * @param written the files written
     * @param kept the files left as they were, as they were already there
     */
    record Result( int written, int kept ) {
    }

    private DemoPackages() {
    }

    /**
     * Downloads the archive and unpacks it into the folder.
     */
    static Result install( URI source, Path folder ) throws IOException, InterruptedException {
        Result result = unpack( download( source ), folder );
        logger.info( "Demo packages from {} in {}: {} files written, {} already there",
                source, folder, result.written(), result.kept() );
        return result;
    }

    /**
     * @return the whole archive; it is unpacked only once it is complete
     */
    static byte[] download( URI source ) throws IOException, InterruptedException {
        return download( source, MAX_DOWNLOAD );
    }

    static byte[] download( URI source, long maxBytes ) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout( CONNECT_TIMEOUT )
                .followRedirects( HttpClient.Redirect.NORMAL )
                .build();
        HttpRequest request = HttpRequest.newBuilder( source ).GET().build();

        CompletableFuture<HttpResponse<byte[]>> pending =
                client.sendAsync( request, info -> new LimitedBody( maxBytes ) );
        HttpResponse<byte[]> response;
        try {
            response = pending.get( DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS );
        } catch ( TimeoutException e ) {
            pending.cancel( true );
            throw new IOException( "The download did not finish in " + DOWNLOAD_TIMEOUT_SECONDS + " seconds" );
        } catch ( InterruptedException e ) {
            pending.cancel( true );
            throw e;
        } catch ( ExecutionException e ) {
            Throwable cause = e.getCause();
            throw cause instanceof IOException ? (IOException) cause : new IOException( cause );
        }

        if ( response.statusCode() != 200 ) {
            throw new IOException( "The server answered HTTP " + response.statusCode() );
        }
        return response.body();
    }

    /**
     * Collects the body, and stops receiving it as soon as it is larger
     * than the limit.
     */
    private static final class LimitedBody implements BodySubscriber<byte[]> {

        private final BodySubscriber<byte[]> bytes = BodySubscribers.ofByteArray();
        private final long maxBytes;
        private Flow.Subscription subscription;
        private long received;
        private boolean stopped;

        LimitedBody( long maxBytes ) {
            this.maxBytes = maxBytes;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return bytes.getBody();
        }

        @Override
        public void onSubscribe( Flow.Subscription subscription ) {
            this.subscription = subscription;
            bytes.onSubscribe( subscription );
        }

        @Override
        public void onNext( List<ByteBuffer> items ) {
            if ( stopped ) {
                return;
            }
            for ( ByteBuffer item : items ) {
                received += item.remaining();
            }
            if ( received > maxBytes ) {
                stopped = true;
                subscription.cancel();
                bytes.onError( new IOException( "The download is larger than " + maxBytes + " bytes" ) );
                return;
            }
            bytes.onNext( items );
        }

        @Override
        public void onError( Throwable error ) {
            if ( !stopped ) {
                bytes.onError( error );
            }
        }

        @Override
        public void onComplete() {
            if ( !stopped ) {
                bytes.onComplete();
            }
        }
    }

    static Result unpack( byte[] zip, Path folder ) throws IOException {
        return unpack( zip, folder, MAX_UNPACKED );
    }

    /**
     * Unpacks the archive into the folder. The whole archive is checked
     * first: an entry outside the folder or a total size over the limit
     * refuses it before anything is written. Files that are there already
     * are kept as they are. Each file is written under a temporary name and
     * renamed when complete. An interrupt stops it before the next file.
     *
     * @param maxBytes the most the files may hold altogether
     */
    static Result unpack( byte[] zip, Path folder, long maxBytes ) throws IOException {
        Path root = folder.toAbsolutePath().normalize();

        List<Path> files = new ArrayList<>();
        long total = 0;
        byte[] buffer = new byte[8192];
        try ( ZipInputStream in = new ZipInputStream( new ByteArrayInputStream( zip ) ) ) {
            for ( ZipEntry entry; ( entry = in.getNextEntry() ) != null; ) {
                stopIfInterrupted();
                Path target = resolve( root, entry.getName() );
                if ( entry.isDirectory() ) {
                    continue;
                }
                for ( int n; ( n = in.read( buffer ) ) > 0; ) {
                    total += n;
                    if ( total > maxBytes ) {
                        throw new IOException( "The archive unpacks to more than " + maxBytes + " bytes" );
                    }
                }
                files.add( target );
            }
        }
        if ( files.isEmpty() ) {
            throw new IOException( "The download has no files in it" );
        }

        int written = 0;
        int kept = 0;
        try ( ZipInputStream in = new ZipInputStream( new ByteArrayInputStream( zip ) ) ) {
            int i = 0;
            for ( ZipEntry entry; ( entry = in.getNextEntry() ) != null; ) {
                if ( entry.isDirectory() ) {
                    continue;
                }
                stopIfInterrupted();
                if ( write( in, files.get( i++ ) ) ) {
                    written++;
                } else {
                    kept++;
                }
            }
        }
        return new Result( written, kept );
    }

    private static void stopIfInterrupted() throws InterruptedIOException {
        if ( Thread.currentThread().isInterrupted() ) {
            throw new InterruptedIOException( "Unpacking was cancelled" );
        }
    }

    private static Path resolve( Path root, String name ) throws IOException {
        try {
            Path target = root.resolve( name ).normalize();
            if ( !target.startsWith( root ) || target.equals( root ) ) {
                throw new IOException( "The archive has an entry outside its folder: " + name );
            }
            return target;
        } catch ( InvalidPathException e ) {
            throw new IOException( "The archive has an entry with an invalid name: " + name, e );
        }
    }

    /**
     * @return true if the file was written, false if it was there already
     */
    private static boolean write( InputStream in, Path target ) throws IOException {
        if ( Files.exists( target ) ) {
            return false;
        }
        Files.createDirectories( target.getParent() );
        Path part = Files.createTempFile( target.getParent(), target.getFileName().toString(), ".part" );
        try {
            Files.copy( in, part, StandardCopyOption.REPLACE_EXISTING );
            Files.move( part, target );
            return true;
        } catch ( FileAlreadyExistsException e ) {
            return false;
        } finally {
            Files.deleteIfExists( part );
        }
    }
}
