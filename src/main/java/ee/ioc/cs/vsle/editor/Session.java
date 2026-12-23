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


import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the Scheme Editor had open, for the next start: {@code session.xml} in
 * the settings folder lists the tabs, and the folder {@code unsaved} beside it
 * holds copies of the schemes with unsaved changes.
 * <p>
 * One running Scheme Editor owns the session. Another one started meanwhile
 * gets none, so that the two cannot drop each other's unsaved schemes.
 */
final class Session implements Closeable {

    /**
     * A tab.
     *
     * @param packageFile the package's XML file
     * @param schemeFile the file the scheme is saved in, or null
     * @param unsaved the copy of the scheme with its unsaved changes, or null
     *            when it has none
     */
    record Tab( String packageFile, String schemeFile, Path unsaved, float zoom, boolean grid, boolean controls,
            boolean ports, boolean names ) {
    }

    /**
     * @param selected the index of the selected tab, -1 without one
     */
    record State( List<Tab> tabs, int selected ) {
    }

    private static final Logger logger = LoggerFactory.getLogger( Session.class );

    static final String FILE_NAME = "session.xml";
    static final String UNSAVED_FOLDER = "unsaved";

    private final Path file;
    private final Path unsavedFolder;
    private final FileChannel lock;
    /** The copies the session file refers to: the next save deletes them. */
    private final Set<Path> current = new HashSet<>();

    private Session( Path folder, FileChannel lock ) {
        file = folder.resolve( FILE_NAME );
        unsavedFolder = folder.resolve( UNSAVED_FOLDER );
        this.lock = lock;
    }

    /**
     * @param folder the settings folder, created if missing
     * @return the session, or empty when another running editor has it or the
     *         folder cannot be used
     */
    static Optional<Session> open( Path folder ) {
        FileChannel channel = null;
        try {
            Files.createDirectories( folder );
            channel = FileChannel.open( folder.resolve( "session.lock" ),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE );
            FileLock lock = channel.tryLock();
            if ( lock != null ) {
                return Optional.of( new Session( folder, channel ) );
            }
            logger.info( "Another Scheme Editor is running and keeps the session" );
        } catch ( OverlappingFileLockException e ) {
            logger.info( "The session is already open" );
        } catch ( IOException e ) {
            logger.error( "Open tabs will not be kept: cannot lock the session in " + folder, e );
        }
        closeQuietly( channel );
        return Optional.empty();
    }

    /**
     * @return what was open, or empty when nothing was saved or the file
     *         cannot be read
     */
    Optional<State> load() {
        if ( !Files.exists( file ) ) {
            return Optional.empty();
        }
        try ( InputStream in = Files.newInputStream( file ) ) {
            Properties props = new Properties();
            props.loadFromXML( in );

            List<Tab> tabs = new ArrayList<>();
            int count = Integer.parseInt( props.getProperty( "tabs" ) );
            for ( int i = 0; i < count; i++ ) {
                tabs.add( readTab( props, "tab." + i + "." ) );
            }
            State state = new State( List.copyOf( tabs ), Integer.parseInt( props.getProperty( "selected", "-1" ) ) );
            refersTo( state );
            return Optional.of( state );
        } catch ( IOException | RuntimeException e ) {
            // copies of unsaved schemes stay in their folder
            logger.error( "Cannot read the open tabs from " + file, e );
            return Optional.empty();
        }
    }

    private Tab readTab( Properties props, String key ) {
        String packageFile = props.getProperty( key + "package" );
        if ( packageFile == null ) {
            throw new IllegalArgumentException( key + "package is missing" );
        }
        String unsaved = props.getProperty( key + "unsaved" );
        return new Tab( packageFile, props.getProperty( key + "scheme" ),
                // only the name counts: the copies are always in their folder
                unsaved == null ? null : unsavedFolder.resolve( Path.of( unsaved ).getFileName() ),
                zoom( props.getProperty( key + "zoom", "1.0" ) ),
                Boolean.parseBoolean( props.getProperty( key + "grid" ) ),
                Boolean.parseBoolean( props.getProperty( key + "controls" ) ),
                Boolean.parseBoolean( props.getProperty( key + "ports" ) ),
                Boolean.parseBoolean( props.getProperty( key + "names" ) ) );
    }

    /** Any other zoom would leave nothing to see. */
    private static float zoom( String value ) {
        float zoom = Float.parseFloat( value );
        return zoom > 0 && zoom <= 100 ? zoom : 1f;
    }

    /**
     * Writes a copy of a scheme with unsaved changes, for {@link Tab#unsaved}.
     *
     * @param title what the file's name starts with
     */
    Path writeUnsaved( String title, byte[] scheme ) throws IOException {
        Files.createDirectories( unsavedFolder );
        String prefix = title.replaceAll( "[^\\p{L}\\p{N}_-]", "_" );
        Path copy = Files.createTempFile( unsavedFolder, prefix.substring( 0, Math.min( 40, prefix.length() ) ) + "-", ".syn" );
        Files.write( copy, scheme );
        return copy;
    }

    /**
     * Replaces the saved session. The copies of unsaved schemes the earlier
     * one referred to are deleted, but only once the new one is in place.
     */
    void save( State state ) throws IOException {
        Properties props = new Properties();
        props.setProperty( "tabs", Integer.toString( state.tabs().size() ) );
        props.setProperty( "selected", Integer.toString( state.selected() ) );
        for ( int i = 0; i < state.tabs().size(); i++ ) {
            Tab tab = state.tabs().get( i );
            String key = "tab." + i + ".";
            props.setProperty( key + "package", tab.packageFile() );
            if ( tab.schemeFile() != null ) {
                props.setProperty( key + "scheme", tab.schemeFile() );
            }
            if ( tab.unsaved() != null ) {
                props.setProperty( key + "unsaved", tab.unsaved().getFileName().toString() );
            }
            props.setProperty( key + "zoom", Float.toString( tab.zoom() ) );
            props.setProperty( key + "grid", Boolean.toString( tab.grid() ) );
            props.setProperty( key + "controls", Boolean.toString( tab.controls() ) );
            props.setProperty( key + "ports", Boolean.toString( tab.ports() ) );
            props.setProperty( key + "names", Boolean.toString( tab.names() ) );
        }

        Path part = file.resolveSibling( FILE_NAME + ".part" );
        try ( OutputStream out = Files.newOutputStream( part ) ) {
            props.storeToXML( out, null );
        }
        Files.move( part, file, StandardCopyOption.REPLACE_EXISTING );

        Set<Path> old = Set.copyOf( current );
        refersTo( state );
        for ( Path copy : old ) {
            if ( !current.contains( copy ) ) {
                try {
                    Files.deleteIfExists( copy );
                } catch ( IOException e ) {
                    logger.warn( "Cannot delete the old copy {}", copy, e );
                }
            }
        }
    }

    /**
     * Leaves a copy where it is for good, for a scheme that could not be
     * opened again.
     */
    void keep( Path unsaved ) {
        current.remove( unsaved );
    }

    private void refersTo( State state ) {
        current.clear();
        for ( Tab tab : state.tabs() ) {
            if ( tab.unsaved() != null ) {
                current.add( tab.unsaved() );
            }
        }
    }

    /** Lets another editor have the session. */
    @Override
    public void close() {
        closeQuietly( lock );
    }

    private static void closeQuietly( FileChannel channel ) {
        if ( channel != null ) {
            try {
                channel.close();
            } catch ( IOException e ) {
                logger.warn( "Cannot close the session lock", e );
            }
        }
    }
}
