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
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.editor.code.CodeEditor.Content;
import ee.ioc.cs.vsle.editor.code.SpecChecker.Problem;

/**
 * Errors are reported where they are: syntax errors at the offending token, the errors found
 * while loading the specification at the statement that was being loaded.
 */
public class SpecCheckerTest {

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
        write( "Broken", "public class Broken {\n"
                + "    /*@ specification Broken {\n"
                + "        double a b;\n"
                + "    } @*/\n"
                + "}\n" );
        context = SpecContext.forDirectory( packageDir );
    }

    private void write( String className, String source ) throws IOException {
        Files.writeString( new File( packageDir, className + ".java" ).toPath(), source, StandardCharsets.UTF_8 );
    }

    private static String scheme( String statements ) {
        return "public class Calc {\n"
                + "    /*@ specification Calc {\n"
                + statements
                + "    } @*/\n"
                + "}\n";
    }

    @Test
    public void correctSpecificationHasNoProblems() {
        String text = scheme( "        Adder a;\n        a.x = 1;\n        a.y = 2;\n        -> a.z;\n" );
        assertEquals( List.of(), SpecChecker.check( text, Content.JAVA, context ) );
    }

    @Test
    public void textWithoutSpecificationHasNoProblems() {
        assertEquals( List.of(), SpecChecker.check( "class Plain { int x = ; }", Content.JAVA, context ) );
    }

    @Test
    public void syntaxErrorIsAtTheOffendingToken() {
        String text = scheme( "        double p q;\n" );
        List<Problem> problems = SpecChecker.check( text, Content.JAVA, context );
        assertEquals( 1, problems.size(), problems.toString() );
        assertEquals( text.indexOf( "q;" ), problems.get( 0 ).getOffset(), problems.toString() );
        assertEquals( 1, problems.get( 0 ).getLength() );
    }

    @Test
    public void longListsOfExpectedTokensAreLeftOut() {
        String text = scheme( "        double = 1;\n" );
        List<Problem> problems = SpecChecker.check( text, Content.JAVA, context );
        assertTrue( !problems.isEmpty(), "a declaration without a name is an error" );
        for ( Problem p : problems ) {
            assertTrue( p.getMessage().length() < 100, p.getMessage() );
        }
    }

    @Test
    public void unknownVariableIsAtItsStatement() {
        String text = scheme( "        Adder a;\n        a.x, w -> a.z {add};\n" );
        List<Problem> problems = SpecChecker.check( text, Content.JAVA, context );
        assertEquals( 1, problems.size(), problems.toString() );
        Problem p = problems.get( 0 );
        assertEquals( "Variable w is not declared", p.getMessage() );
        int statement = text.indexOf( "a.x, w" );
        assertEquals( statement, p.getOffset() );
        assertEquals( text.indexOf( ';', statement ) - statement, p.getLength(), "the statement up to its semicolon" );
    }

    @Test
    public void syntaxErrorInAComponentIsAtTheDeclarationThatLoadsIt() {
        String text = scheme( "        Broken b;\n" );
        List<Problem> problems = SpecChecker.check( text, Content.JAVA, context );
        assertEquals( 1, problems.size(), problems.toString() );
        Problem p = problems.get( 0 );
        assertEquals( text.indexOf( "Broken b" ), p.getOffset() );
        assertTrue( p.getMessage().startsWith( "In Broken: " ), p.getMessage() );
        assertTrue( p.getMessage().endsWith( "(line 3)" ), p.getMessage() );
        assertTrue( !p.getMessage().contains( "\n" ), p.getMessage() );
    }

    @Test
    public void componentThatUsesItselfIsAtItsDeclaration() throws IOException {
        write( "Circular", "public class Circular {\n    /*@ specification Circular {\n        Circular c;\n    }@*/\n}\n" );
        String text = scheme( "        Circular a;\n" );
        List<Problem> problems = SpecChecker.check( text, Content.JAVA, context );
        assertEquals( 1, problems.size(), problems.toString() );
        Problem p = problems.get( 0 );
        assertEquals( text.indexOf( "Circular a" ), p.getOffset() );
        assertEquals( "The specification of class Circular uses itself, directly or through other classes", p.getMessage() );
    }

    @Test
    public void missingSuperclassIsOnTheHeaderLine() {
        String text = "public class Calc {\n    /*@ specification Calc super Missing {\n        double v;\n    } @*/\n}\n";
        List<Problem> problems = SpecChecker.check( text, Content.JAVA, context );
        assertEquals( 1, problems.size(), problems.toString() );
        Problem p = problems.get( 0 );
        int line = text.indexOf( "specification" );
        assertTrue( p.getOffset() >= text.lastIndexOf( '\n', line ) && p.getOffset() + p.getLength() <= text.indexOf( '\n', line ),
                "on the line of the header: " + p );
        assertTrue( p.getMessage().contains( "Missing" ), p.getMessage() );
    }

    @Test
    public void withoutAPackageOnlyTheSyntaxIsChecked() {
        String text = scheme( "        Adder a;\n        a.x, w -> a.z {add};\n" );
        assertEquals( List.of(), SpecChecker.check( text, Content.JAVA, null ) );
        assertEquals( 1, SpecChecker.check( scheme( "        double p q;\n" ), Content.JAVA, null ).size() );
    }

    @Test
    public void statementsAreCheckedWithOffsetsOfTheirOwn() {
        String text = "adder.x = 1;\nadder.y = ;\n";
        List<Problem> problems = SpecChecker.check( text, Content.SPEC_STATEMENTS, context );
        assertEquals( 1, problems.size(), problems.toString() );
        assertEquals( text.indexOf( " ;" ) + 1, problems.get( 0 ).getOffset(), problems.toString() );

        assertEquals( List.of(), SpecChecker.check( "adder.x = 1;\n-> adder.z;\n", Content.SPEC_STATEMENTS, context ) );
    }

    /**
     * The lexer reads from a character that starts no token to the end of the text, so the
     * parser finds the text ended there; the error is at the character instead.
     */
    @Test
    public void characterThatStartsNoTokenIsTheError() {
        String text = scheme( "        double x#;\n" );
        assertEquals( List.of( new Problem( text.indexOf( '#' ), 1, "Unexpected '#'" ) ),
                SpecChecker.check( text, Content.JAVA, context ) );
        assertEquals( List.of( new Problem( 8, 1, "Unexpected '#'" ) ),
                SpecChecker.check( "double x#;\n", Content.SPEC_STATEMENTS, context ) );

        String unclosed = scheme( "        double y z;\n        String s = \"abc;\n" );
        assertEquals( List.of( new Problem( unclosed.indexOf( "z;" ), 1, "extraneous input 'z' expecting ';'" ),
                new Problem( unclosed.indexOf( '"' ), 1, "Invalid string literal" ) ),
                SpecChecker.check( unclosed, Content.JAVA, context ), "with the errors before it" );

        // the lexer reads the token after the end marker too, but that is Java, not the specification
        String javaAfter = text.replace( "double x#;", "double x;" ).replace( "} @*/", "} @*/ #" );
        assertEquals( List.of(), SpecChecker.check( javaAfter, Content.JAVA, context ) );
    }

    @Test
    public void errorAtTheEndOfStatementsStaysInTheText() {
        String text = "adder.x = 1";
        List<Problem> problems = SpecChecker.check( text, Content.SPEC_STATEMENTS, context );
        assertEquals( 1, problems.size(), problems.toString() );
        Problem p = problems.get( 0 );
        assertTrue( p.getOffset() >= 0 && p.getOffset() + p.getLength() <= text.length(), p.toString() );
    }
}
