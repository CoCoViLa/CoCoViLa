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
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.sun.net.httpserver.HttpServer;

/**
 * A local server that answers as GitHub does for a repository's releases.
 */
final class FakeReleases implements AutoCloseable {

    final URI uri;
    private final HttpServer server;
    private final Map<String, byte[]> files = new ConcurrentHashMap<>();

    /**
     * @param latest the tag of the latest release
     */
    FakeReleases( String latest ) throws IOException {
        server = HttpServer.create( new InetSocketAddress( InetAddress.getLoopbackAddress(), 0 ), 0 );
        uri = URI.create( "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort()
                + "/releases/" );
        server.createContext( "/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            byte[] body = files.getOrDefault( path, new byte[0] );
            int status = files.containsKey( path ) ? 200 : 404;
            if ( path.equals( "/releases/latest" ) ) {
                exchange.getResponseHeaders().set( "Location", uri + "tag/" + latest );
                status = 302;
            } else if ( path.startsWith( "/releases/download/" ) && status == 200 ) {
                // GitHub serves the files from another place
                exchange.getResponseHeaders().set( "Location", "/files" + path );
                files.put( "/files" + path, body );
                status = 302;
            }
            exchange.sendResponseHeaders( status, status == 200 ? body.length : -1 );
            if ( status == 200 ) {
                try ( OutputStream out = exchange.getResponseBody() ) {
                    out.write( body );
                }
            }
            exchange.close();
        } );
        server.start();
    }

    void add( String version, String name, byte[] content ) {
        files.put( "/releases/download/" + version + "/" + name, content );
    }

    /** Adds an installer and a checksum file with the hash of the given content. */
    void addInstaller( String version, String name, byte[] content, byte[] hashed ) throws Exception {
        add( version, name, content );
        String hash = HexFormat.of().formatHex( MessageDigest.getInstance( "SHA-256" ).digest( hashed ) );
        add( version, Updates.CHECKSUMS,
                ( "0".repeat( 64 ) + "  other.msi\n" + hash + "  " + name + "\n" ).getBytes( StandardCharsets.UTF_8 ) );
    }

    @Override
    public void close() {
        server.stop( 0 );
    }
}
