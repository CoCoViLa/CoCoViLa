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
        genFileDir = RuntimeProperties.getGenFileDir();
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
    void absoluteGeneratedFolderIsKept() {
        String absolute = Path.of( System.getProperty( "java.io.tmpdir" ), "gen" ).toString();
        RuntimeProperties.setGenFileDir( absolute );
        assertEquals( absolute, RuntimeProperties.getGenFileDir() );
    }
}
