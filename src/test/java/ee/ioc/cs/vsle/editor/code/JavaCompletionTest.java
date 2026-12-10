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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.FontMetrics;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;

import javax.swing.JList;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.text.AbstractDocument;
import javax.tools.ToolProvider;

import org.fife.rsta.ac.java.JavaCellRenderer;
import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.TemplateCompletion;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.editor.code.CodeEditor.Content;

/**
 * In the Java code around the specifications, completion offers the members of what is before
 * a dot, and otherwise the names in scope and the classes: those of the JDK's API, CoCoViLa's
 * API and JFreeChart, and the jars of the package.
 */
public class JavaCompletionTest {

    /** A package class, with the caret at "|" in a method. */
    private static final String CLASS = "import java.util.*;\n"
            + "import javax.swing.JFrame;\n"
            + "import ee.ioc.cs.vsle.api.ProgramContext;\n"
            + "public class Gear {\n"
            + "    /*@ specification Gear {\n"
            + "        double r, w, v;\n"
            + "        r, w -> v {speed};\n"
            + "    } @*/\n"
            + "    private List<String> names = new ArrayList<String>();\n"
            + "    double speed( double r, double w ) {\n"
            + "        Runnable later = () -> System.out.println( r );\n"
            + "        JFrame frame = new JFrame();\n"
            + "        int count = 0;\n"
            + "        |\n"
            + "        return r * w;\n"
            + "    }\n"
            + "    void spin() {}\n"
            + "}\n";

    @TempDir
    File packageDir;

    private RSyntaxTextArea textArea;

    /** A provider for the class with {@code code} at the caret, which is at the end of the code. */
    private CodeCompletionProvider at( String code, SpecContext context ) {
        return atText( CLASS.replace( "|", code + "|" ), context );
    }

    /** A provider for {@code text}, with the caret at its "|". */
    private CodeCompletionProvider atText( String withCaret, SpecContext context ) {
        textArea = new CodeEditor( Content.JAVA, null ).getTextArea();
        textArea.setText( withCaret.replace( "|", "" ) );
        textArea.setCaretPosition( withCaret.indexOf( '|' ) );
        return new CodeCompletionProvider( textArea, Content.JAVA, context );
    }

    private List<String> offered( String code ) {
        return offered( code, null );
    }

    private List<String> offered( String code, SpecContext context ) {
        CodeCompletionProvider provider = at( code, context );
        return names( provider.getCompletions( textArea ) );
    }

    private static List<String> names( List<Completion> completions ) {
        return completions.stream().map( Completion::getInputText ).collect( Collectors.toList() );
    }

    /** Chooses the completion of the class {@code className} at the caret, as the popup does on Enter. */
    private void choose( CodeCompletionProvider provider, String className ) {
        insert( provider, find( provider, className ) );
    }

    private Completion find( CodeCompletionProvider provider, String className ) {
        return provider.getCompletions( textArea ).stream()
                .filter( c -> className.equals( JavaCompletion.qualifiedName( c ) ) )
                .findFirst().orElseThrow( () -> new AssertionError( className + " is not offered" ) );
    }

    private void insert( CodeCompletionProvider provider, Completion chosen ) {
        textArea.discardAllEdits();
        ( (CodeCompletionProvider.Popup) provider.install( textArea ) ).insertCompletion( chosen, false );
    }

    @Test
    public void membersOfWhatIsBeforeTheDot() {
        List<String> names = offered( "System.out.pri" );
        assertTrue( names.containsAll( List.of( "print", "printf", "println" ) ), names.toString() );
        assertTrue( names.stream().allMatch( n -> n.toLowerCase( Locale.ROOT ).startsWith( "pri" ) ), names.toString() );
        assertTrue( offered( "names." ).containsAll( List.of( "add", "size", "iterator" ) ), "a field" );
        assertTrue( offered( "frame.setTi" ).contains( "setTitle" ), "a local variable" );
        assertTrue( offered( "this.na" ).contains( "names" ), "this" );
    }

    /**
     * The language support sorts its list one way and searches it another, which loses some
     * names that start as typed and keeps some that do not.
     */
    @Test
    public void everyNameThatStartsAsTypedAndNoOther() {
        assertTrue( offered( "frame.setFocusab" ).containsAll( List.of( "setFocusable", "setFocusableWindowState" ) ),
                offered( "frame.setFocusab" ).toString() );
        assertTrue( offered( "System.gete" ).contains( "getenv" ), offered( "System.gete" ).toString() );
        assertTrue( offered( "Math.IE" ).contains( "IEEEremainder" ), offered( "Math.IE" ).toString() );
        assertFalse( offered( "Math.ab" ).contains( "IEEEremainder" ), offered( "Math.ab" ).toString() );
    }

    @Test
    public void namesInScope() {
        assertTrue( offered( "cou" ).contains( "count" ), "a local variable" );
        assertTrue( offered( "nam" ).contains( "names" ), "a field" );
        assertTrue( offered( "sp" ).containsAll( List.of( "speed", "spin" ) ), "methods" );
    }

    @Test
    public void classesOfTheJdkThatCanBeUsed() {
        List<String> names = offered( "ArrayLi" );
        assertEquals( 1, names.stream().filter( "ArrayList"::equals ).count(),
                "imported and found by its name, offered once: " + names );
        assertTrue( offered( "Collecti" ).containsAll( List.of( "Collection", "Collections" ) ) );
        assertEquals( List.of(), offered( "CollationDa" ), "sun.text.resources is not exported" );
    }

    @Test
    public void classesOfCoCoViLaAndJFreeChart() {
        assertTrue( offered( "ProgramContext." ).containsAll( List.of( "getScheme", "getFieldValue" ) ),
                offered( "ProgramContext." ).toString() );
        assertTrue( offered( "JFreeCh" ).contains( "JFreeChart" ) );
    }

    /** Compiles a class into a jar of the package. */
    private void jar( String jarName, String className, String source ) throws IOException {
        File sources = new File( packageDir, "src" );
        File file = new File( sources, className + ".java" );
        file.getParentFile().mkdirs();
        Files.writeString( file.toPath(), source );
        assertEquals( 0, ToolProvider.getSystemJavaCompiler().run( null, null, null, file.getPath() ) );
        try ( OutputStream out = Files.newOutputStream( new File( packageDir, jarName ).toPath() );
                JarOutputStream jar = new JarOutputStream( out ) ) {
            jar.putNextEntry( new JarEntry( className + ".class" ) );
            jar.write( Files.readAllBytes( new File( sources, className + ".class" ).toPath() ) );
        }
    }

    @Test
    public void classesOfThePackagesJars() throws IOException {
        jar( "widgets.jar", "widgets/Widget", "package widgets;\npublic class Widget { public void spin() {} }" );
        SpecContext context = SpecContext.forDirectory( packageDir );

        assertTrue( offered( "Widg", context ).contains( "Widget" ) );
        assertTrue( offered( "widgets.Widget widget = null;\n        widget.", context ).contains( "spin" ) );
        assertFalse( offered( "Widg" ).contains( "Widget" ), "without the package" );
    }

    /** Undoing the completion takes back the name and the import together, and leaves what was typed. */
    @Test
    public void aClassChosenIsImported() throws Exception {
        CodeCompletionProvider provider = at( "", null );
        String[] typed = new String[1];
        // on the event thread, where the caret follows the typing and the edits group as they do in the editor
        SwingUtilities.invokeAndWait( () -> {
            textArea.discardAllEdits();
            for ( char letter : "JFreeCh".toCharArray() ) {
                textArea.replaceSelection( String.valueOf( letter ) );
            }
            typed[0] = textArea.getText();
            Completion chart = find( provider, "org.jfree.chart.JFreeChart" );
            ( (CodeCompletionProvider.Popup) provider.install( textArea ) ).insertCompletion( chart, false );
        } );
        String text = textArea.getText();
        assertTrue( text.contains( "import ee.ioc.cs.vsle.api.ProgramContext;\nimport org.jfree.chart.JFreeChart;\n" ), text );
        assertTrue( text.contains( "        JFreeChart\n" ), text );
        SwingUtilities.invokeAndWait( textArea::undoLastAction );
        assertEquals( typed[0], textArea.getText() );
    }

    @Test
    public void aNestedClassComesWithItsTopLevelClass() {
        String code = "class A {\n    void m() {\n        AbstractM|\n    }\n}\n";
        choose( atText( code, null ), "java.util.AbstractMap.SimpleEntry" );
        assertEquals( "import java.util.AbstractMap;\n" + code.replace( "AbstractM|", "AbstractMap.SimpleEntry" ),
                textArea.getText() );

        String hidden = "import java.lang.reflect.Proxy;\n" + code.replace( "AbstractM|", "Prox|" );
        choose( atText( hidden, null ), "java.net.Proxy.Type" );
        assertEquals( hidden.replace( "Prox|", "java.net.Proxy.Type" ), textArea.getText() );
    }

    @Test
    public void aClassOfTheCodesOwnPackageIsNotImported() {
        String code = "package java.util;\nclass A {\n    void m() {\n        ArrayLi|\n    }\n}\n";
        choose( atText( code, null ), "java.util.ArrayList" );
        assertEquals( code.replace( "ArrayLi|", "ArrayList" ), textArea.getText() );
    }

    @Test
    public void aClassImportedAlreadyOrOfJavaLangIsNotImportedAgain() {
        String[][] cases = { { "ArrayLi", "java.util.ArrayList" }, { "StringBuil", "java.lang.StringBuilder" },
                { "JFra", "javax.swing.JFrame" } };
        for ( String[] c : cases ) {
            CodeCompletionProvider provider = at( c[0], null );
            String expected = textArea.getText().replace( c[0] + "\n", c[1].substring( c[1].lastIndexOf( '.' ) + 1 ) + "\n" );
            choose( provider, c[1] );
            assertEquals( expected, textArea.getText(), c[1] );
        }
    }

    @Test
    public void aClassWhoseNameAnotherImportTakesIsWrittenWithItsPackage() {
        String code = "import java.awt.List;\nclass A {\n    void m() {\n        Lis|\n    }\n}\n";
        CodeCompletionProvider provider = atText( code, null );
        choose( provider, "java.util.List" );
        assertEquals( code.replace( "Lis|", "java.util.List" ), textArea.getText() );
        provider = atText( code, null );
        choose( provider, "java.awt.List" );
        assertEquals( code.replace( "Lis|", "List" ), textArea.getText() );

        String withWildcard = "import java.awt.*;\n" + code.replace( "java.awt.List", "java.util.List" );
        choose( atText( withWildcard, null ), "java.awt.List" );
        assertEquals( withWildcard.replace( "Lis|", "java.awt.List" ), textArea.getText(),
                "an import by name hides the classes of the same name a wildcard imports" );
    }

    @Test
    public void aNameWrittenAfterItsPackageGetsNothingMore() {
        String code = "import java.awt.List;\nclass A {\n    void m() {\n        Lis|;\n        java.util.Lis;\n    }\n}\n";
        CodeCompletionProvider provider = atText( code, null );
        Completion utilList = find( provider, "java.util.List" );
        textArea.setCaretPosition( textArea.getText().indexOf( "java.util.Lis" ) + "java.util.Lis".length() );
        insert( provider, utilList );
        assertEquals( code.replace( "|", "" ).replace( "java.util.Lis;", "java.util.List;" ), textArea.getText() );
    }

    @Test
    public void aClassTwoPackagesImportedWholeHaveIsImportedByName() {
        String code = "import java.awt.*;\nimport java.util.*;\nclass A {\n    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( code, null ), "java.util.List" );
        assertEquals( code.replace( "import java.util.*;", "import java.util.*;\nimport java.util.List;" )
                .replace( "Lis|", "List" ), textArea.getText() );

        String alone = "import java.util.*;\nclass A {\n    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( alone, null ), "java.util.List" );
        assertEquals( alone.replace( "Lis|", "List" ), textArea.getText() );
    }

    @Test
    public void javaLangIsImportedWholeToo() throws IOException {
        jar( "threads.jar", "threads/Thread", "package threads;\npublic class Thread {}" );
        SpecContext context = SpecContext.forDirectory( packageDir );
        String code = "import threads.*;\nclass A {\n    void m() {\n        Threa|\n    }\n}\n";
        choose( atText( code, context ), "java.lang.Thread" );
        assertEquals( code.replace( "threads.*;", "threads.*;\nimport java.lang.Thread;" ).replace( "Threa|", "Thread" ),
                textArea.getText() );
        choose( atText( code, context ), "threads.Thread" );
        assertEquals( code.replace( "threads.*;", "threads.*;\nimport threads.Thread;" ).replace( "Threa|", "Thread" ),
                textArea.getText() );
    }

    @Test
    public void aClassOfTheCodesPackageHidesTheClassesImportedWhole() {
        String code = "package java.awt;\nimport java.util.*;\nclass A {\n    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( code, null ), "java.util.List" );
        assertEquals( code.replace( "java.util.*;", "java.util.*;\nimport java.util.List;" ).replace( "Lis|", "List" ),
                textArea.getText() );
    }

    @Test
    public void staticImportsTakeNamesToo() {
        String byName = "import static java.awt.RenderingHints.Key;\nclass A {\n    void m() {\n        Ke|\n    }\n}\n";
        choose( atText( byName, null ), "java.security.Key" );
        assertEquals( byName.replace( "Ke|", "java.security.Key" ), textArea.getText() );

        String whole = "import java.security.*;\nimport static java.awt.RenderingHints.*;\nclass A {\n    void m() {\n        Ke|\n    }\n}\n";
        choose( atText( whole, null ), "java.security.Key" );
        assertEquals( whole.replace( "RenderingHints.*;", "RenderingHints.*;\nimport java.security.Key;" ).replace( "Ke|", "Key" ),
                textArea.getText() );
    }

    @Test
    public void aClassThatIsNotPublicIsNoClash() throws IOException {
        jar( "lists.jar", "lists/List", "package lists;\nclass List {}" );
        String code = "import lists.*;\nimport java.util.*;\nclass A {\n    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( code, SpecContext.forDirectory( packageDir ) ), "java.util.List" );
        assertEquals( code.replace( "Lis|", "List" ), textArea.getText() );
    }

    @Test
    public void anImportByNameHidesJavaLangAndTheCodesOwnPackage() throws IOException {
        jar( "threads.jar", "threads/Thread", "package threads;\npublic class Thread {}" );
        SpecContext context = SpecContext.forDirectory( packageDir );
        String code = "package p;\nimport threads.Thread;\nclass A {\n    void m() {\n        Threa|\n    }\n}\n";
        choose( atText( code, context ), "java.lang.Thread" );
        assertEquals( code.replace( "Threa|", "java.lang.Thread" ), textArea.getText() );

        String ownPackage = "package java.util;\nimport java.awt.List;\nclass A {\n    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( ownPackage, null ), "java.util.List" );
        assertEquals( ownPackage.replace( "Lis|", "java.util.List" ), textArea.getText() );
    }

    @Test
    public void aClassOfTheCodesNameIsWrittenWithItsPackage() {
        String code = "class List {\n    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( code, null ), "java.util.List" );
        assertEquals( code.replace( "Lis|", "java.util.List" ), textArea.getText() );

        String member = "import java.util.*;\nclass A {\n    static class B {\n        interface List {}\n    }\n"
                + "    void m() {\n        Lis|\n    }\n}\n";
        choose( atText( member, null ), "java.util.List" );
        assertEquals( member.replace( "Lis|", "java.util.List" ), textArea.getText(), "a member type at any depth" );

        for ( String parameters : new String[] { "class A<List, T extends Comparable<T>> {\n    void m() {",
                "class A {\n    public static <K extends Map<K, ? super K>, List> void m() {" } ) {
            String generic = parameters + "\n        Lis|\n    }\n}\n";
            choose( atText( generic, null ), "java.util.List" );
            assertEquals( generic.replace( "Lis|", "java.util.List" ), textArea.getText(), "a type parameter" );
        }
    }

    /** Names used as type arguments, or compared, are no type parameters. */
    @Test
    public void typeArgumentsHideNothing() {
        String code = "import java.util.*;\nclass A<T extends Map<String, List>> {\n    Map<String, List> m;\n"
                + "    void m(int i, int List) {\n        for (; i < List; i++) {}\n        Set<Map<String, List>> s;\n        Lis|\n    }\n}\n";
        choose( atText( code, null ), "java.util.List" );
        assertEquals( code.replace( "Lis|", "List" ), textArea.getText() );
    }

    @Test
    public void theImportGoesAfterTheStaticOnes() {
        String code = "import java.util.*;\nimport static java.lang.Math.max;\nclass A {\n    void m() {\n        JFreeCh|\n    }\n}\n";
        choose( atText( code, null ), "org.jfree.chart.JFreeChart" );
        assertEquals( code.replace( "max;", "max;\nimport org.jfree.chart.JFreeChart;" ).replace( "JFreeCh|", "JFreeChart" ),
                textArea.getText() );
    }

    @Test
    public void theFirstImportGoesAfterThePackageOrAtTheTop() {
        String code = "class A {\n    void m() {\n        JFreeCh|\n    }\n}\n";
        choose( atText( code, null ), "org.jfree.chart.JFreeChart" );
        assertEquals( "import org.jfree.chart.JFreeChart;\n" + code.replace( "JFreeCh|", "JFreeChart" ), textArea.getText() );
        choose( atText( "package p;\n" + code, null ), "org.jfree.chart.JFreeChart" );
        assertEquals( "package p;\n\nimport org.jfree.chart.JFreeChart;\n" + code.replace( "JFreeCh|", "JFreeChart" ),
                textArea.getText() );
    }

    @Test
    public void theImportGoesAfterTheSemicolonPastComments() {
        String code = "package p /* a */ ;\nimport java.util.List // b\n    ;\nclass A {\n    void m() {\n        JFreeCh|\n    }\n}\n";
        choose( atText( code, null ), "org.jfree.chart.JFreeChart" );
        assertEquals( code.replace( "    ;\n", "    ;\nimport org.jfree.chart.JFreeChart;\n" ).replace( "JFreeCh|", "JFreeChart" ),
                textArea.getText() );
        String packageOnly = "package p /* a */ ;\nclass A {\n    void m() {\n        JFreeCh|\n    }\n}\n";
        choose( atText( packageOnly, null ), "org.jfree.chart.JFreeChart" );
        assertEquals( packageOnly.replace( "p /* a */ ;", "p /* a */ ;\n\nimport org.jfree.chart.JFreeChart;" )
                .replace( "JFreeCh|", "JFreeChart" ), textArea.getText() );
    }

    /** The import goes after the import or package above it, even before its semicolon is typed. */
    @Test
    public void anImportOrPackageWithoutItsSemicolonYetIsFollowedRightAway() {
        for ( String above : new String[] { "import java.util.List", "package p" } ) {
            String code = above + "\nclass A {\n    int a;\n    void m() {\n        JFreeCh|\n    }\n}\n";
            choose( atText( code, null ), "org.jfree.chart.JFreeChart" );
            String text = textArea.getText();
            assertTrue( text.indexOf( "import org.jfree.chart.JFreeChart;" ) < text.indexOf( "class A" ), text );
            assertTrue( text.contains( "    int a;\n    void m() {\n        JFreeChart\n" ), text );
        }
    }

    /** As in the package statement: an import goes in after the name is written, so not below it. */
    @Test
    public void aNameAboveWhereTheImportGoesGetsItsPackage() {
        String code = "package Lis|;\nclass A {\n}\n";
        choose( atText( code, null ), "java.util.List" );
        assertEquals( code.replace( "Lis|", "java.util.List" ), textArea.getText() );
    }

    @Test
    public void anImportStatementGetsThePackageNotAnotherImport() {
        String code = "import java.util.ArrayLi|;\nclass A {\n}\n";
        choose( atText( code, null ), "java.util.ArrayList" );
        assertEquals( code.replace( "ArrayLi|", "ArrayList" ), textArea.getText() );

        String unqualified = "import ArrayLi|;\nclass A {\n}\n";
        choose( atText( unqualified, null ), "java.util.ArrayList" );
        assertEquals( unqualified.replace( "ArrayLi|", "java.util.ArrayList" ), textArea.getText() );
    }

    @Test
    public void specificationsKeepTheirOwnCompletions() throws IOException {
        Files.writeString( new File( packageDir, "Gear.java" ).toPath(), CLASS.replace( "|", "" ),
                StandardCharsets.UTF_8 );
        String inSpec = CLASS.replace( "|", "" ).replace( "r, w -> v {speed};\n", "r, w -> v {speed};\n        |\n" );

        CodeCompletionProvider provider = atText( inSpec, SpecContext.forDirectory( packageDir ) );
        List<String> names = names( provider.getCompletions( textArea ) );
        assertTrue( names.containsAll( List.of( "r", "w", "v", "double" ) ), names.toString() );
        assertFalse( names.contains( "ArrayList" ), names.toString() );

        provider = atText( inSpec, null );
        assertEquals( List.of(), provider.getCompletions( textArea ), "a specification without its package" );
    }

    @Test
    public void nothingInCommentsAndStrings() {
        for ( String code : new String[] { "// System.out.", "/* System.out.", "String s = \"System.out." } ) {
            CodeCompletionProvider provider = at( code, null );
            assertEquals( List.of(), provider.getCompletions( textArea ), code );
            assertNull( provider.getAlreadyEnteredText( textArea ), code );
        }
        CodeCompletionProvider provider = at( "System.out.pri", null );
        assertEquals( "pri", provider.getAlreadyEnteredText( textArea ) );
    }

    @Test
    public void opensByItselfAfterADotInJavaCode() {
        CodeCompletionProvider provider = at( "System.", null );
        int dot = textArea.getCaretPosition() - 1;
        assertTrue( provider.isAutoActivateOkay( textArea, dot ) );
        assertFalse( at( "// System.", null ).isAutoActivateOkay( textArea, textArea.getCaretPosition() - 1 ), "in a comment" );
        assertFalse( at( "Syst", null ).isAutoActivateOkay( textArea, textArea.getCaretPosition() - 1 ), "after a letter" );
    }

    @Test
    public void statementsHaveNoJavaCompletion() throws IOException {
        assertFalse( CodeCompletionProvider.hasCompletions( Content.SPEC_STATEMENTS, null ) );
        assertTrue( CodeCompletionProvider.hasCompletions( Content.JAVA, null ) );
        RSyntaxTextArea statements = new CodeEditor( Content.SPEC_STATEMENTS, null ).getTextArea();
        statements.setText( "System.out." );
        statements.setCaretPosition( statements.getText().length() );
        CodeCompletionProvider provider = new CodeCompletionProvider( statements, Content.SPEC_STATEMENTS,
                SpecContext.forDirectory( packageDir ) );
        assertFalse( names( provider.getCompletions( statements ) ).contains( "println" ) );
    }

    /**
     * The popup draws a row with the renderer of the provider its completion is from, if it has
     * one, and otherwise with its own: so neither has one, and the popup's draws every row in
     * the editor's font.
     */
    @Test
    public void everyRowIsDrawnByTheEditorsRenderer() throws IOException {
        Files.writeString( new File( packageDir, "Gear.java" ).toPath(), CLASS.replace( "|", "" ),
                StandardCharsets.UTF_8 );
        String inSpec = CLASS.replace( "|", "" ).replace( "r, w -> v {speed};\n", "r, w -> v {speed};\n        |\n" );
        CodeCompletionProvider provider = atText( inSpec, SpecContext.forDirectory( packageDir ) );
        List<Completion> spec = provider.getCompletions( textArea );
        textArea.setCaretPosition( textArea.getText().indexOf( "int count = 0;" ) );
        List<Completion> java = provider.getCompletions( textArea );
        assertFalse( spec.isEmpty() || java.isEmpty() );
        for ( Completion c : List.of( spec.get( 0 ), java.get( 0 ) ) ) {
            assertNull( c.getProvider().getListCellRenderer(), c + " is drawn by its provider's renderer" );
        }
        assertEquals( provider.getRenderer(), provider.install( textArea ).getListCellRenderer() );
    }

    /** The popup takes the width of its rows: a Java row measures what it draws, not its placeholder. */
    @Test
    public void javaRowsAreAsWideAsTheirText() {
        CodeCompletionProvider provider = at( "System.out.printl", null );
        List<Completion> completions = provider.getCompletions( textArea );
        Completion println = completions.stream().filter( c -> c.getInputText().equals( "println" ) ).findFirst()
                .orElseThrow();
        JList<Object> list = new JList<>();
        CompletionRenderer renderer = provider.getRenderer();
        renderer.setDisplayFont( textArea.getFont() );
        int width = renderer.getListCellRendererComponent( list, println, 0, false, false ).getPreferredSize().width;

        FontMetrics metrics = textArea.getFontMetrics( textArea.getFont() );
        int text = metrics.stringWidth( "println(" ) + metrics.stringWidth( ") : void - PrintStream" );
        assertTrue( width > text, width + " is not wider than " + text );
        int placeholder = new JavaCellRenderer().getListCellRendererComponent( list, println, 0, false, false )
                .getPreferredSize().width;
        assertTrue( width > placeholder, width + " is not wider than the placeholder's " + placeholder );
    }

    /**
     * Templates, such as "for" and "sysout", insert their text only through parameter
     * assistance, which the editor does not use: without it, they would delete the name typed.
     */
    @Test
    public void noTemplates() {
        CodeCompletionProvider provider = at( "fo", null );
        List<Completion> completions = provider.getCompletions( textArea );
        assertTrue( completions.stream().noneMatch( c -> c instanceof TemplateCompletion ), names( completions ).toString() );
        assertEquals( List.of(), offered( "sysou" ) );
    }

    /** Java code is completed without a package too, until the editor is disposed. */
    @Test
    public void completionStopsWithTheEditor() {
        CodeEditor editor = new CodeEditor( Content.JAVA, null );
        KeyStroke ctrlSpace = AutoCompletion.getDefaultTriggerKey();
        assertNotNull( editor.getTextArea().getInputMap().get( ctrlSpace ) );
        editor.dispose();
        assertNull( editor.getTextArea().getInputMap().get( ctrlSpace ) );
    }

    /** Completion reads the document through a view of its own, which leaves the document when the editor stops. */
    @Test
    public void lettingGoOfTheDocument() {
        CodeCompletionProvider provider = at( "System.out.pri", null );
        AbstractDocument document = (AbstractDocument) textArea.getDocument();
        int listeners = document.getDocumentListeners().length;
        assertFalse( provider.getCompletions( textArea ).isEmpty() );
        assertTrue( document.getDocumentListeners().length > listeners );
        provider.dispose();
        assertEquals( listeners, document.getDocumentListeners().length );
    }

    /** Best first, then by name ignoring case: the language support's own order puts IEEEremainder before abs. */
    @Test
    public void sortedByRelevanceAndName() {
        CodeCompletionProvider provider = at( "Math.", null );
        List<Completion> completions = provider.getCompletions( textArea );
        for ( int i = 1; i < completions.size(); i++ ) {
            Completion before = completions.get( i - 1 );
            Completion after = completions.get( i );
            assertTrue( before.getRelevance() > after.getRelevance() || before.getRelevance() == after.getRelevance()
                    && String.CASE_INSENSITIVE_ORDER.compare( before.getInputText(), after.getInputText() ) <= 0,
                    before.getInputText() + " before " + after.getInputText() );
        }
        assertTrue( names( completions ).containsAll( List.of( "abs", "IEEEremainder" ) ) );
    }
}
