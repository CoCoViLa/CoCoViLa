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

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import org.fife.rsta.ac.java.JarManager;
import org.fife.rsta.ac.java.PackageMapNode;
import org.fife.rsta.ac.java.buildpath.ClasspathLibraryInfo;
import org.fife.rsta.ac.java.buildpath.JarLibraryInfo;
import org.fife.rsta.ac.java.buildpath.LibraryInfo;
import org.fife.rsta.ac.java.buildpath.ZipSourceLocation;
import org.fife.rsta.ac.java.classreader.ClassFile;
import org.jfree.chart.JFreeChart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ee.ioc.cs.vsle.api.ProgramContext;
import ee.ioc.cs.vsle.ccl.CCL;
import ee.ioc.cs.vsle.editor.RuntimeProperties;

/**
 * The classes Java completion offers, as package classes compile against them: the API of the
 * JDK, CoCoViLa's API and JFreeChart, and the jars of a package and on the compilation
 * classpath set by the user.
 */
final class JavaClasses {

    private static final Logger logger = LoggerFactory.getLogger( JavaClasses.class );

    private static Future<List<LibraryInfo>> shared;

    private JavaClasses() {
    }

    /**
     * The classes every package compiles against. They are read once, in the background,
     * from the first call on: the JDK's take a moment.
     */
    static synchronized Future<List<LibraryInfo>> shared() {
        if ( shared == null ) {
            FutureTask<List<LibraryInfo>> task = new FutureTask<>( JavaClasses::readShared );
            Thread thread = new Thread( task, "Java completion classes" );
            thread.setDaemon( true );
            thread.start();
            shared = task;
        }
        return shared;
    }

    /**
     * A new index of the classes offered in the code of a package, waiting for the shared
     * classes to be read.
     *
     * @param packageDir the package's directory, or null for code of no package
     */
    static JarManager index( File packageDir ) {
        JarManager index = new JarManager();
        for ( LibraryInfo library : awaitShared() ) {
            add( index, library );
        }
        if ( packageDir != null ) {
            for ( LibraryInfo library : ofPackage( packageDir ) ) {
                add( index, library );
            }
        }
        return index;
    }

    private static List<LibraryInfo> awaitShared() {
        try {
            return shared().get();
        } catch ( InterruptedException e ) {
            Thread.currentThread().interrupt();
        } catch ( ExecutionException e ) {
            logger.warn( "Cannot read the classes for Java completion", e.getCause() );
        }
        return List.of();
    }

    private static void add( JarManager index, LibraryInfo library ) {
        try {
            index.addClassFileSource( library );
        } catch ( IOException | RuntimeException e ) {
            logger.warn( "Cannot read the classes of {} for Java completion", library.getLocationAsString(), e );
        }
    }

    private static List<LibraryInfo> readShared() {
        List<LibraryInfo> libraries = new ArrayList<>();
        try {
            libraries.add( new JdkApi() );
        } catch ( IOException | RuntimeException e ) {
            logger.warn( "Cannot read the JDK's classes for Java completion", e );
        }
        libraries.add( fromClasspath( ProgramContext.class, "ee/ioc/cs/vsle/api/" ) );
        libraries.add( fromClasspath( JFreeChart.class, "org/jfree/" ) );
        return libraries;
    }

    /**
     * The jars and zips in the package's directory and on the compilation classpath set by the
     * user. Not the directories on the classpath: the language support reads a directory
     * whole, all its subdirectories too, before the first completion.
     */
    private static List<LibraryInfo> ofPackage( File dir ) {
        List<File> files = new ArrayList<>();
        File[] inDir = CCL.getLibraryFiles( dir );
        if ( inDir != null ) {
            files.addAll( List.of( inDir ) );
        }
        String[] classpath = RuntimeProperties.getCompilationClasspaths();
        if ( classpath != null ) {
            for ( String path : classpath ) {
                files.add( new File( path.trim() ) );
            }
        }
        List<LibraryInfo> libraries = new ArrayList<>();
        for ( File file : files ) {
            String name = file.getName().toLowerCase( Locale.ROOT );
            if ( file.isFile() && ( name.endsWith( ".jar" ) || name.endsWith( ".zip" ) ) ) {
                libraries.add( new JarLibraryInfo( file ) );
            }
        }
        return libraries;
    }

    /** The classes under {@code prefix} in the jar or directory that {@code anchor} was loaded from. */
    private static LibraryInfo fromClasspath( Class<?> anchor, String prefix ) {
        List<String> names = new ArrayList<>();
        try {
            for ( String entry : classEntries( anchor, prefix ) ) {
                names.add( entry.substring( 0, entry.length() - ".class".length() ).replace( '/', '.' ) );
            }
        } catch ( IOException | URISyntaxException | RuntimeException e ) {
            logger.warn( "Cannot list the classes of {} for Java completion", prefix, e );
        }
        return new ClasspathLibraryInfo( names );
    }

    /** The class file entries, such as {@code a/b/C.class}, under {@code prefix} where {@code anchor} is from. */
    static List<String> classEntries( Class<?> anchor, String prefix ) throws IOException, URISyntaxException {
        CodeSource source = anchor.getProtectionDomain().getCodeSource();
        if ( source == null ) {
            return List.of();
        }
        Path location = Path.of( source.getLocation().toURI() );
        List<String> entries = new ArrayList<>();
        if ( Files.isDirectory( location ) ) {
            Path dir = location.resolve( prefix );
            if ( Files.isDirectory( dir ) ) {
                try ( Stream<Path> files = Files.walk( dir ) ) {
                    files.map( file -> location.relativize( file ).toString().replace( File.separatorChar, '/' ) )
                            .filter( JavaClasses::isClass ).forEach( entries::add );
                }
            }
        } else {
            try ( JarFile jar = new JarFile( location.toFile() ) ) {
                jar.stream().map( JarEntry::getName ).filter( name -> name.startsWith( prefix ) && isClass( name ) )
                        .forEach( entries::add );
            }
        }
        return entries;
    }

    private static boolean isClass( String entry ) {
        return entry.endsWith( ".class" ) && !entry.endsWith( "module-info.class" )
                && !entry.endsWith( "package-info.class" );
    }

    /**
     * The classes of the packages the JDK's modules export to all code, read from the image
     * of the running JDK. The packages they keep to themselves, such as {@code sun.*}, cannot
     * be used, so they are not offered.
     */
    static final class JdkApi extends LibraryInfo {

        private static final String LOCATION = "jrt:/";

        /** Entry names, such as {@code java/util/List.class}, and their files in the image. */
        private final Map<String, Path> entries;

        JdkApi() throws IOException {
            FileSystem image = FileSystems.getFileSystem( URI.create( LOCATION ) );
            Map<String, Path> found = new HashMap<>();
            for ( ModuleReference module : ModuleFinder.ofSystem().findAll() ) {
                ModuleDescriptor descriptor = module.descriptor();
                for ( ModuleDescriptor.Exports exports : descriptor.exports() ) {
                    if ( exports.isQualified() ) {
                        continue;
                    }
                    String dir = exports.source().replace( '.', '/' );
                    Path path = image.getPath( "/modules", descriptor.name(), dir );
                    if ( !Files.isDirectory( path ) ) {
                        continue;
                    }
                    try ( Stream<Path> files = Files.list( path ) ) {
                        for ( Path file : (Iterable<Path>) files::iterator ) {
                            String name = file.getFileName().toString();
                            if ( isClass( name ) ) {
                                found.putIfAbsent( dir + "/" + name, file );
                            }
                        }
                    }
                }
            }
            entries = Map.copyOf( found );
            // the sources give the names of parameters, which class files do not keep
            File sources = new File( System.getProperty( "java.home" ), "lib/src.zip" );
            if ( sources.isFile() ) {
                setSourceLocation( new ZipSourceLocation( sources ) );
            }
        }

        /** The number of classes. */
        int size() {
            return entries.size();
        }

        @Override
        public PackageMapNode createPackageMap() {
            PackageMapNode root = new PackageMapNode();
            entries.keySet().forEach( root::add );
            return root;
        }

        @Override
        public ClassFile createClassFile( String entryName ) throws IOException {
            Path file = entries.get( entryName );
            if ( file == null ) {
                return null; // as the language support's own libraries answer
            }
            try ( DataInputStream in = new DataInputStream( new ByteArrayInputStream( Files.readAllBytes( file ) ) ) ) {
                return new ClassFile( in );
            }
        }

        @Override
        public ClassFile createClassFileBulk( String entryName ) throws IOException {
            return createClassFile( entryName );
        }

        @Override
        public void bulkClassFileCreationStart() {
            // the image stays open
        }

        @Override
        public void bulkClassFileCreationEnd() {
            // the image stays open
        }

        @Override
        public int compareTo( LibraryInfo other ) {
            return other == this ? 0 : LOCATION.compareTo( Objects.toString( other.getLocationAsString(), "" ) );
        }

        @Override
        public long getLastModified() {
            return 0;
        }

        @Override
        public String getLocationAsString() {
            return LOCATION;
        }

        @Override
        public int hashCodeImpl() {
            return LOCATION.hashCode();
        }
    }
}
