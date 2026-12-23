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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SchemeFileTest {

    private static final File PIPELINE = new File( "src/test/resources/packages/calc/pipeline.syn" );

    @TempDir
    Path temp;

    @Test
    void theNameTellsASchemeFile() {
        assertTrue( SchemeFile.isScheme( new File( "a/Ex2.SYN" ) ) );
        assertFalse( SchemeFile.isScheme( new File( "a.syn/Dif.xml" ) ) );
    }

    @Test
    void thePackageBesideTheSchemeIsFound() throws IOException {
        assertEquals( "Calc", SchemeFile.packageName( PIPELINE ) );
        assertEquals( Optional.of( new File( "calc.xml" ) ),
                SchemeFile.packageBeside( PIPELINE, "Calc" ).map( file -> new File( file.getName() ) ) );
    }

    @Test
    void otherFilesBesideTheSchemeAreNotThePackage() throws IOException {
        Files.writeString( temp.resolve( "a.xml" ), "<package><name>Other</name></package>" );
        Files.writeString( temp.resolve( "b.xml" ), "not xml" );
        Files.writeString( temp.resolve( "c.xml" ), "<table><name>Calc</name></table>" );
        Files.createDirectory( temp.resolve( "d.xml" ) );
        File scheme = temp.resolve( "s.syn" ).toFile();
        assertEquals( Optional.empty(), SchemeFile.packageBeside( scheme, "Calc" ) );

        File calc = Files.writeString( temp.resolve( "e.xml" ), "<package>\n<!-- c --><name>Calc</name></package>" ).toFile();
        assertEquals( Optional.of( calc ), SchemeFile.packageBeside( scheme, "Calc" ) );
    }

    @Test
    void anythingElseIsNotAScheme() throws IOException {
        for ( String content : new String[] { "", "text", "<package/>", "<scheme/>" } ) {
            File file = Files.writeString( temp.resolve( "s.syn" ), content ).toFile();
            assertThrows( IOException.class, () -> SchemeFile.packageName( file ), content );
        }
    }
}
