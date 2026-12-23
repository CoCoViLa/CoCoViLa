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


import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the package of a scheme file that is opened on its own, e.g. with a
 * double click. A scheme file only has the package's name.
 */
final class SchemeFile {

    private static final Logger logger = LoggerFactory.getLogger( SchemeFile.class );

    private SchemeFile() {
    }

    static boolean isScheme( File file ) {
        return hasExtension( file, ".syn" );
    }

    /**
     * @return the name of the package the scheme was built with
     * @throws IOException if the file is not a scheme
     */
    static String packageName( File scheme ) throws IOException {
        String name = read( scheme, reader -> reader.getLocalName().equals( "scheme" )
                ? reader.getAttributeValue( null, "package" )
                : null );
        if ( name == null ) {
            throw new IOException( "It is not a scheme file." );
        }
        return name;
    }

    /**
     * @return the package file with the given name in the scheme's folder
     */
    static Optional<File> packageBeside( File scheme, String packageName ) {
        File[] files = scheme.getAbsoluteFile().getParentFile().listFiles( file -> hasExtension( file, ".xml" ) );
        if ( files == null ) {
            return Optional.empty();
        }
        Arrays.sort( files );
        for ( File file : files ) {
            try {
                if ( packageName.equals( read( file, SchemeFile::nameOfPackage ) ) ) {
                    return Optional.of( file );
                }
            } catch ( IOException e ) {
                logger.debug( "{} is not a package", file, e );
            }
        }
        return Optional.empty();
    }

    private static String nameOfPackage( XMLStreamReader reader ) throws XMLStreamException {
        if ( !reader.getLocalName().equals( "package" ) ) {
            return null;
        }
        while ( reader.next() != XMLStreamConstants.END_DOCUMENT ) {
            if ( reader.isStartElement() ) {
                return reader.getLocalName().equals( "name" ) ? reader.getElementText() : null;
            }
        }
        return null;
    }

    private interface RootReader {
        String read( XMLStreamReader atRoot ) throws XMLStreamException;
    }

    private static String read( File file, RootReader root ) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        // the DTDs are the application's own and are not beside the files
        factory.setProperty( XMLInputFactory.SUPPORT_DTD, false );
        factory.setProperty( XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false );
        try ( InputStream in = new FileInputStream( file ) ) {
            XMLStreamReader reader = factory.createXMLStreamReader( in );
            while ( reader.hasNext() ) {
                if ( reader.next() == XMLStreamConstants.START_ELEMENT ) {
                    return root.read( reader );
                }
            }
            return null;
        } catch ( XMLStreamException e ) {
            throw new IOException( "It cannot be read: " + e.getMessage(), e );
        }
    }

    private static boolean hasExtension( File file, String extension ) {
        return file.getName().toLowerCase( Locale.ROOT ).endsWith( extension );
    }
}
