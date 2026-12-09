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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.fife.ui.rsyntaxtextarea.LinkGenerator;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Class names are links while the platform's shortcut key is held. */
public class SpecLinkGeneratorTest {

    /**
     * On macOS, Ctrl+click is a right click and opens the context menu, so links have to take
     * Cmd+click there. The text area's constructor picks that key for the platform; installing
     * the links must leave it as it is.
     */
    @Test
    public void linksKeepThePlatformsLinkKey() {
        List<Integer> masks = new ArrayList<>();
        RSyntaxTextArea textArea = new RSyntaxTextArea() {
            @Override
            public void setLinkScanningMask( int mask ) {
                super.setLinkScanningMask( mask );
                masks.add( mask );
            }
        };
        assertEquals( 1, masks.size(), "the constructor sets the platform's key" );
        int before = masks.size();
        SpecLinkGenerator.install( textArea, null, ( file, newWindow ) -> {
        } );
        assertEquals( List.of(), masks.subList( before, masks.size() ) );
    }

    @TempDir
    File packageDir;

    /** Opening the class of the file the editor shows would only load the same file again. */
    @Test
    public void theClassOfTheFileShownIsNotALink() throws IOException {
        for ( String name : new String[] { "Adder", "Sensor" } ) {
            Files.writeString( new File( packageDir, name + ".java" ).toPath(), "class " + name + " {}\n" );
        }
        CodeEditor editor = new CodeEditor( CodeEditor.Content.JAVA, SpecContext.forDirectory( packageDir ) );
        String text = "class Adder { Sensor sensor; }\n";
        editor.load( text );
        int adder = text.indexOf( "Adder" ) + 1;
        int sensor = text.indexOf( "Sensor" ) + 1;

        editor.setSourceFile( new File( packageDir, "../" + packageDir.getName() + "/Adder.java" ) );
        editor.setClassOpener( ( file, newWindow ) -> {
        } );
        RSyntaxTextArea textArea = editor.getTextArea();
        LinkGenerator links = textArea.getLinkGenerator();
        assertNull( links.isLinkAtOffset( textArea, adder ), "the file shown, by another path" );
        assertNotNull( links.isLinkAtOffset( textArea, sensor ) );

        editor.setSourceFile( new File( packageDir, "Sensor.java" ) );
        assertNotNull( links.isLinkAtOffset( textArea, adder ), "after opening another file" );
        assertNull( links.isLinkAtOffset( textArea, sensor ) );

        editor.setSourceFile( null );
        assertNotNull( links.isLinkAtOffset( textArea, sensor ), "a new text" );
        editor.dispose();
    }
}
