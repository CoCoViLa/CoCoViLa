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

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RuntimePropertiesTest {

    private static final Path WORK_FOLDER = Path.of( System.getProperty( "user.home" ), "CoCoViLa" );

    private String genFileDir;

    @BeforeEach
    void remember() {
        genFileDir = RuntimeProperties.getGenFileDirSetting();
    }

    @AfterEach
    void restore() {
        RuntimeProperties.setGenFileDir( genFileDir );
    }

    @Test
    void workFolderIsInHome() {
        assertEquals( WORK_FOLDER.toString(), RuntimeProperties.getWorkFolder() );
    }

    @Test
    void generatedFolderIsResolvedInTheWorkFolder() {
        RuntimeProperties.setGenFileDir( "generated" );
        assertEquals( WORK_FOLDER.resolve( "generated" ).toString(), RuntimeProperties.getGenFileDir() );
    }

    @Test
    void theDefaultGeneratedFolderIsSavedBlank() {
        // so that it follows the home folder and the default
        RuntimeProperties.setGenFileDir( WORK_FOLDER.resolve( "generated" ).toString() );
        assertEquals( "", RuntimeProperties.getGenFileDirSetting() );
        assertEquals( WORK_FOLDER.resolve( "generated" ).toString(), RuntimeProperties.getGenFileDir() );
    }

    @Test
    void aRelativeGeneratedFolderIsSavedRelative() {
        RuntimeProperties.setGenFileDir( "out" );
        assertEquals( "out", RuntimeProperties.getGenFileDirSetting() );
        assertEquals( WORK_FOLDER.resolve( "out" ).toString(), RuntimeProperties.getGenFileDir() );
    }

    @Test
    void settingTheShownFolderBackKeepsARelativeSetting() {
        // the Options dialog shows the resolved folder and sets it back on OK
        RuntimeProperties.setGenFileDir( "out" );
        RuntimeProperties.setGenFileDir( RuntimeProperties.getGenFileDir() );
        assertEquals( "out", RuntimeProperties.getGenFileDirSetting() );
    }

    @Test
    void invalidGeneratedFolderIsTheDefault() {
        RuntimeProperties.setGenFileDir( "gen\0erated" );
        assertEquals( WORK_FOLDER.resolve( "generated" ).toString(), RuntimeProperties.getGenFileDir() );
        assertEquals( "", RuntimeProperties.getGenFileDirSetting() );
    }

    @Test
    void absoluteGeneratedFolderIsKept() {
        String absolute = Path.of( System.getProperty( "java.io.tmpdir" ), "gen" ).toString();
        RuntimeProperties.setGenFileDir( absolute );
        assertEquals( absolute, RuntimeProperties.getGenFileDir() );
    }
}
