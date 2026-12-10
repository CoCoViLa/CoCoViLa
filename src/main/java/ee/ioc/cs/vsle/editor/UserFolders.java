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
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The folders CoCoViLa keeps its files in, whatever folder it was started
 * in: the settings folder ({@code ~/.cocovila}, on Windows
 * {@code %APPDATA%\CoCoViLa}) and the work folder {@code ~/CoCoViLa}, which
 * holds what people open themselves, such as the generated programs.
 */
final class UserFolders {

    private static final Logger logger = LoggerFactory.getLogger( UserFolders.class );

    static final String SETTINGS_FILE_NAME = "config.xml";

    private final Path settingsFolder;
    private final Path workFolder;
    private final Path startFolder;

    UserFolders( String osName, Map<String, String> env, Path home, Path startFolder ) {
        this.startFolder = startFolder;
        workFolder = home.resolve( "CoCoViLa" );

        if ( osName.startsWith( "Windows" ) ) {
            String appData = env.get( "APPDATA" );
            Path roaming = appData != null && !appData.isBlank()
                    ? Path.of( appData )
                    : home.resolve( "AppData" ).resolve( "Roaming" );
            settingsFolder = roaming.resolve( "CoCoViLa" );
        } else {
            settingsFolder = home.resolve( ".cocovila" );
        }
    }

    static UserFolders ofThisMachine() {
        return new UserFolders( System.getProperty( "os.name" ), System.getenv(),
                Path.of( System.getProperty( "user.home" ) ),
                Path.of( System.getProperty( "user.dir" ) ) );
    }

    Path settingsFolder() {
        return settingsFolder;
    }

    Path settingsFile() {
        return settingsFolder.resolve( SETTINGS_FILE_NAME );
    }

    Path workFolder() {
        return workFolder;
    }

    /**
     * @param setting the generated files folder as set by the user: a path
     *            relative to the work folder, an absolute path, or blank for
     *            the default. A path this system cannot use is the default.
     */
    Path generatedFolder( String setting ) {
        Path defaultFolder = workFolder.resolve( "generated" );
        if ( setting == null || setting.isBlank() ) {
            return defaultFolder;
        }
        try {
            return workFolder.resolve( setting.strip() );
        } catch ( InvalidPathException e ) {
            logger.warn( "Generated files go to {}: \"{}\" is not a valid folder", defaultFolder, setting );
            return defaultFolder;
        }
    }

    /**
     * @return what to store for a generated files folder: blank for the
     *         default, so that it follows the home folder, else the folder
     *         as given
     */
    String generatedSetting( String folder ) {
        return generatedFolder( folder ).equals( generatedFolder( null ) ) ? "" : folder.strip();
    }

    /**
     * The settings file to read. When there is none yet, the settings of an
     * earlier version are copied into place first: from the start folder,
     * where the jar used to keep them, or from the work folder, where the
     * Java Web Start version did. The old file is left as it was.
     *
     * @return the settings file, which need not exist; or the old file when
     *         copying it failed
     */
    Path settingsToRead() {
        if ( Files.exists( settingsFile() ) ) {
            return settingsFile();
        }
        for ( Path folder : List.of( startFolder, workFolder ) ) {
            Path old = folder.resolve( SETTINGS_FILE_NAME );
            if ( Files.isRegularFile( old ) ) {
                return importSettings( old );
            }
        }
        return settingsFile();
    }

    /**
     * Copies old settings into the settings file, unless the file has
     * appeared meanwhile, e.g. saved by another instance.
     *
     * @return the settings file, or the old file when copying failed
     */
    Path importSettings( Path old ) {
        try {
            Files.createDirectories( settingsFolder );
            try {
                Files.copy( old, settingsFile() );
                logger.info( "Settings imported from {}", old );
            } catch ( FileAlreadyExistsException e ) {
                // keep the newer settings
            }
        } catch ( IOException e ) {
            logger.error( "Cannot copy the settings from " + old + " to " + settingsFile(), e );
            return old;
        }
        return settingsFile();
    }
}
