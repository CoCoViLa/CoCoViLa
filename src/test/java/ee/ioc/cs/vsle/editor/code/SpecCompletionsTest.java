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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import javax.swing.JTextArea;

import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.Completion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.editor.code.CodeEditor.Content;
import ee.ioc.cs.vsle.editor.code.SpecCompletions.Item;
import ee.ioc.cs.vsle.editor.code.SpecCompletions.Kind;
import ee.ioc.cs.vsle.synthesize.CodeGenerator;
import ee.ioc.cs.vsle.vclass.Alias;
import ee.ioc.cs.vsle.vclass.AliasLength;
import ee.ioc.cs.vsle.vclass.ClassField;
import ee.ioc.cs.vsle.vclass.GObj;
import ee.ioc.cs.vsle.vclass.VPackage;

/**
 * Completion offers the variables of a component after its name and a dot, and otherwise
 * what is in scope: variables, the package's types and keywords.
 */
public class SpecCompletionsTest {

    @TempDir
    File packageDir;

    private SpecContext context;

    @BeforeEach
    public void writePackage() throws IOException {
        write( "Adder", "public class Adder {\n"
                + "    /*@ specification Adder {\n"
                + "        double x, y, z;\n"
                + "        x, y -> z {add};\n"
                + "    } @*/\n"
                + "    public double add( double x, double y ) { return x + y; }\n"
                + "}\n" );
        write( "Sensor", "public class Sensor {\n"
                + "    /*@ specification Sensor {\n"
                + "        Adder adder;\n"
                + "        int reading;\n"
                + "    } @*/\n"
                + "}\n" );
        write( "Base", "public class Base {\n"
                + "    /*@ specification Base {\n"
                + "        int count;\n"
                + "    } @*/\n"
                + "}\n" );
        context = SpecContext.forDirectory( packageDir );
    }

    private void write( String className, String source ) throws IOException {
        Files.writeString( new File( packageDir, className + ".java" ).toPath(), source, StandardCharsets.UTF_8 );
    }

    /** Completions at the "|" in the text. */
    private List<Item> completionsAt( String textWithCaret, Content content ) {
        int caret = textWithCaret.indexOf( '|' );
        String text = textWithCaret.substring( 0, caret ) + textWithCaret.substring( caret + 1 );
        return SpecCompletions.at( text, caret, content, context );
    }

    private static String scheme( String statements ) {
        return "public class Calc {\n"
                + "    /*@ specification Calc super Base {\n"
                + "        Adder a;\n"
                + "        Sensor s;\n"
                + statements
                + "    } @*/\n"
                + "    void notSpec() { |}\n"
                + "}\n";
    }

    private static List<String> names( List<Item> items ) {
        return items.stream().map( Item::getName ).collect( Collectors.toList() );
    }

    @Test
    public void variablesOfAComponentAfterItsName() {
        String text = scheme( "        a.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( new Item( "x", Kind.VARIABLE, "double" ), new Item( "y", Kind.VARIABLE, "double" ),
                new Item( "z", Kind.VARIABLE, "double" ) ), completionsAt( text, Content.JAVA ) );
    }

    @Test
    public void typedPartNarrowsTheVariables() {
        String text = scheme( "        a.Y|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( "y" ), names( completionsAt( text, Content.JAVA ) ) );
    }

    @Test
    public void pathsAreFollowed() {
        String text = scheme( "        s.adder.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( "x", "y", "z" ), names( completionsAt( text, Content.JAVA ) ) );
    }

    @Test
    public void unknownNamesHaveNoVariables() {
        String text = scheme( "        nothing.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of(), completionsAt( text, Content.JAVA ) );
        text = scheme( "        s.reading.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of(), completionsAt( text, Content.JAVA ), "a primitive has no variables" );
    }

    @Test
    public void wordStartOffersVariablesTypesAndKeywords() {
        String text = scheme( "        a|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        List<Item> items = completionsAt( text, Content.JAVA );
        assertTrue( items.contains( new Item( "a", Kind.VARIABLE, "Adder" ) ), items.toString() );
        assertTrue( items.contains( new Item( "Adder", Kind.TYPE, "class" ) ), items.toString() );
        assertTrue( items.contains( new Item( "alias", Kind.KEYWORD, "keyword" ) ), items.toString() );
        assertTrue( !names( items ).contains( "Sensor" ), "only words starting with what is typed: " + items );
    }

    /** The number of variables of an alias is written {@code alias.length}. */
    @Test
    public void anAliasOffersItsLength() throws IOException {
        write( "Mixer", "public class Mixer {\n"
                + "    /*@ specification Mixer {\n"
                + "        double a, b;\n"
                + "        alias (double) both = (a, b);\n"
                + "    } @*/\n"
                + "}\n" );
        List<Item> length = List.of( new Item( "length", Kind.VARIABLE, "int" ) );
        String declared = scheme( "        alias (double) allT = (*.T);\n        allT.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( length, completionsAt( declared, Content.JAVA ), "declared in the text" );

        String component = scheme( "        Mixer m;\n        m.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( new Item( "a", Kind.VARIABLE, "double" ), new Item( "b", Kind.VARIABLE, "double" ),
                new Item( "both", Kind.VARIABLE, "alias" ) ), completionsAt( component, Content.JAVA ) );
        assertEquals( length, completionsAt( component.replace( "m.|", "m.both.le|" ), Content.JAVA ), "of a component" );

        context = context.withVariables( Map.of( "all", "alias" ) );
        assertEquals( length, completionsAt( "all.|", Content.SPEC_STATEMENTS ), "of the object of an extended specification" );
    }

    @Test
    public void inheritedVariablesAreInScope() {
        String text = scheme( "        co|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( new Item( "count", Kind.VARIABLE, "int" ), new Item( "const", Kind.KEYWORD, "keyword" ) ),
                completionsAt( text, Content.JAVA ) );
    }

    @Test
    public void nothingOutsideTheSpecification() {
        assertEquals( List.of(), completionsAt( scheme( "" ), Content.JAVA ), "in the Java after it" );
        String inComment = scheme( "        // a.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of(), completionsAt( inComment, Content.JAVA ) );
        String inString = scheme( "        n = \"a.|\";\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of(), completionsAt( inString, Content.JAVA ) );
    }

    @Test
    public void statementsUseTheVariablesOfTheirContext() {
        context = context.withVariables( Map.of( "adder", "Adder" ) );
        assertEquals( List.of( "x", "y", "z" ), names( completionsAt( "adder.x = 1;\nadder.|", Content.SPEC_STATEMENTS ) ) );
        assertTrue( completionsAt( "ad|", Content.SPEC_STATEMENTS ).contains( new Item( "adder", Kind.VARIABLE, "Adder" ) ) );
    }

    /** The package descriptor shows some variables as properties; the statements see them all. */
    @Test
    public void anObjectsStatementsSeeAllItsSpecificationVariables() {
        GObj sensor = new GObj();
        sensor.setClassName( "Sensor" );
        ClassField reading = new ClassField( "reading", "int" );
        Alias all = new Alias( "all", "double" );
        sensor.addSpecField( new ClassField( CodeGenerator.SPEC_OBJECT_NAME, "String" ) );
        sensor.addSpecField( new ClassField( "adder", "Adder" ) );
        sensor.addSpecField( reading );
        sensor.addSpecField( all );
        sensor.addSpecField( new AliasLength( all, "Sensor" ) );
        sensor.addSpecField( new ClassField( "adder.x", "double" ) ); // a nested property
        sensor.addField( reading );
        context = SpecContext.forObject( new VPackage( new File( packageDir, "pkg.xml" ) ), sensor );

        assertEquals( Map.of( "adder", "Adder", "reading", "int", "all", "alias" ), context.getVariables() );
        assertEquals( List.of( "x", "y", "z" ), names( completionsAt( "adder.|", Content.SPEC_STATEMENTS ) ) );
    }

    @Test
    public void chosenCompletionReplacesTheWholeTypedName() {
        context = context.withVariables( Map.of( "$count", "int", "under_score", "int" ) );
        for ( String typed : new String[] { "$co", "under_s" } ) {
            JTextArea textArea = new JTextArea( "x = 1;\n" + typed );
            textArea.setCaretPosition( textArea.getText().length() );
            SpecCompletionProvider provider = new SpecCompletionProvider( Content.SPEC_STATEMENTS, context );
            List<Completion> completions = provider.getCompletions( textArea );
            assertEquals( 1, completions.size(), completions.toString() );
            new AutoCompletion( provider ) {
                {
                    install( textArea );
                    insertCompletion( completions.get( 0 ) );
                }
            };
            assertEquals( "x = 1;\n" + completions.get( 0 ).getReplacementText(), textArea.getText() );
        }
    }

    /** A specification marker in a comment or a string starts nothing, as the highlighting shows. */
    @Test
    public void markersInCommentsAndStringsStartNoSpecification() {
        String inComment = scheme( "        // example /*@ co|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of(), completionsAt( inComment, Content.JAVA ) );
        String inJavaString = "class Calc {\n    String s = \"/*@\";\n    int a|\n}\n";
        assertEquals( List.of(), completionsAt( inJavaString, Content.JAVA ) );
        String inJavaComment = "class Calc {\n    // see /*@\n    int a|\n}\n";
        assertEquals( List.of(), completionsAt( inJavaComment, Content.JAVA ) );

        String afterComment = scheme( "        /* note */ a.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( "x", "y", "z" ), names( completionsAt( afterComment, Content.JAVA ) ) );
        String afterString = scheme( "        s = \"a\\\"b\"; a.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of( "x", "y", "z" ), names( completionsAt( afterString, Content.JAVA ) ) );
        String inString = scheme( "        s = \"a\\\" a.|\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        assertEquals( List.of(), completionsAt( inString, Content.JAVA ), "an escaped quote does not close it" );
    }

    private static List<String> replacements( List<Completion> completions ) {
        return completions.stream().map( Completion::getReplacementText ).collect( Collectors.toList() );
    }

    /**
     * The popup asks again on every key typed while it is open; the place stays the same. Once
     * it has closed, the candidates are found again: the classes may have changed meanwhile.
     */
    @Test
    public void candidatesAreKeptWhileThePopupShowsThem() {
        List<String> found = new ArrayList<>();
        SpecCompletionProvider provider = new SpecCompletionProvider( Content.SPEC_STATEMENTS,
                context.withVariables( Map.of( "adder", "Adder" ) ), ( request, c ) -> {
                    found.add( "found" );
                    return SpecCompletions.candidates( request, c );
                } );
        boolean[] popupVisible = { false };
        long[] now = { 0 };
        provider.setPopupVisible( () -> popupVisible[0] );
        provider.setClock( () -> now[0] );
        JTextArea textArea = new JTextArea( "adder." );
        textArea.setCaretPosition( 6 );
        assertEquals( List.of( "x", "y", "z" ), replacements( provider.getCompletions( textArea ) ) );
        popupVisible[0] = true;
        now[0] += TimeUnit.MINUTES.toNanos( 1 );
        textArea.append( "Y" );
        textArea.setCaretPosition( 7 );
        assertEquals( List.of( "y" ), replacements( provider.getCompletions( textArea ) ) );
        assertEquals( 1, found.size(), "typing more of the name" );

        popupVisible[0] = false;
        assertEquals( List.of( "y" ), replacements( provider.getCompletions( textArea ) ) );
        assertEquals( 2, found.size(), "after the popup closed" );

        popupVisible[0] = true;
        textArea.setText( "adder.x = 1;\nad" );
        textArea.setCaretPosition( textArea.getText().length() );
        assertEquals( List.of( "adder", "Adder" ), replacements( provider.getCompletions( textArea ) ) );
        assertEquals( 3, found.size(), "another place" );
    }

    /** The popup opens a moment after a dot: the candidates are found meanwhile, off the event thread. */
    @Test
    public void candidatesAreFoundInTheBackgroundAfterADot() throws InterruptedException {
        CountDownLatch release = new CountDownLatch( 1 );
        List<String> threads = new CopyOnWriteArrayList<>();
        SpecCompletionProvider provider = new SpecCompletionProvider( Content.SPEC_STATEMENTS,
                context.withVariables( Map.of( "adder", "Adder" ) ), ( request, c ) -> {
                    threads.add( Thread.currentThread().getName() );
                    try {
                        release.await( 10, TimeUnit.SECONDS );
                    } catch ( InterruptedException e ) {
                        Thread.currentThread().interrupt();
                    }
                    return SpecCompletions.candidates( request, c );
                } );
        JTextArea textArea = new JTextArea( "x = 1;\nadder." );
        assertTrue( provider.isAutoActivateOkay( textArea, textArea.getText().length() - 1 ) );
        assertTrue( release.getCount() == 1, "did not wait for the candidates" );
        release.countDown();

        textArea.setCaretPosition( textArea.getText().length() );
        assertEquals( List.of( "x", "y", "z" ), replacements( provider.getCompletions( textArea ) ) );
        assertEquals( List.of( "Specification completion" ), threads );
        assertTrue( !provider.isAutoActivateOkay( new JTextArea( "// adder." ), 8 ), "not in a comment" );
    }

    /** AutoComplete sorts the list the provider returns, also when it is empty. */
    @Test
    public void ctrlSpaceOutsideTheSpecificationOffersNothing() {
        SpecCompletionProvider provider = new SpecCompletionProvider( Content.JAVA, context );
        String withCaret = scheme( "        // a comment|\n" );
        for ( int caret : new int[] { withCaret.indexOf( '|' ), withCaret.lastIndexOf( '|' ) - 1 } ) {
            JTextArea textArea = new JTextArea( withCaret.replace( "|", "" ) );
            textArea.setCaretPosition( caret );
            assertEquals( List.of(), provider.getCompletions( textArea ), "at " + caret );
        }
    }

    @Test
    public void autoActivationOnlyInSpecificationText() {
        String text = scheme( "        a.\n" ).replace( "notSpec() { |}", "notSpec() { }" );
        int afterDot = text.indexOf( "a.\n" ) + 2;
        assertTrue( SpecCompletions.isInSpecification( text, afterDot, Content.JAVA ) );
        assertTrue( !SpecCompletions.isInSpecification( text, text.indexOf( "notSpec" ), Content.JAVA ) );
        assertTrue( !SpecCompletions.isInSpecification( text, text.indexOf( "class Calc" ), Content.JAVA ) );
    }
}
