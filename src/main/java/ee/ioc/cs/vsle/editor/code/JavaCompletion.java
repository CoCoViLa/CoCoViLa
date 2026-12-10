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

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;

import org.fife.rsta.ac.java.JarManager;
import org.fife.rsta.ac.java.JavaCompletionProvider;
import org.fife.rsta.ac.java.classreader.ClassFile;
import org.fife.rsta.ac.java.rjc.ast.CompilationUnit;
import org.fife.rsta.ac.java.rjc.ast.ImportDeclaration;
import org.fife.rsta.ac.java.rjc.ast.TypeDeclaration;
import org.fife.rsta.ac.java.rjc.lexer.Scanner;
import org.fife.rsta.ac.java.rjc.lexer.Token;
import org.fife.rsta.ac.java.rjc.lexer.TokenTypes;
import org.fife.rsta.ac.java.rjc.parser.ASTFactory;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.TemplateCompletion;
import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Completion in the Java code of a text area, as RSTA's language support finds it: after a
 * dot, the members of what is before it; otherwise the names in scope and the classes. The
 * classes are those of {@link JavaClasses}; the text area's own code is parsed at each request.
 * <p>
 * The language support narrows its list to what has been typed in a way that loses some
 * names, such as {@code setFocusable} after {@code frame.setFocusab}: it sorts the list one way
 * and searches it another. So the list is asked for where the typed name starts, which gives
 * all of it, and narrowed here.
 */
final class JavaCompletion {

    private static final Logger logger = LoggerFactory.getLogger( JavaCompletion.class );

    /**
     * The language support logs at INFO what it cannot resolve, which is most of what is typed;
     * its loggers are those of java.util.logging. Kept here, as the logging keeps only weak
     * references to its loggers, with the level set on them.
     */
    private static final java.util.logging.Logger LANGUAGE_SUPPORT_LOG = java.util.logging.Logger.getLogger( "org.fife.rsta.ac" );

    static {
        LANGUAGE_SUPPORT_LOG.setLevel( Level.WARNING );
    }

    /**
     * The completions of classes, and their method that gives the name of the class with its
     * package. The language support keeps the class to itself; its own popup adds the import
     * of the class chosen with that name, as {@link #insertionFor} does.
     */
    private static final Class<?> CLASS_COMPLETION;
    private static final Method CLASS_NAME;

    static {
        Class<?> type = null;
        Method name = null;
        try {
            type = Class.forName( "org.fife.rsta.ac.java.ClassCompletion" );
            name = type.getMethod( "getClassName", boolean.class );
            name.setAccessible( true );
        } catch ( ReflectiveOperationException | RuntimeException e ) {
            logger.warn( "Classes chosen in Java completion will not be imported", e );
        }
        CLASS_COMPLETION = type;
        CLASS_NAME = name;
    }

    /** Best first, then by name: a total order, which the completions' own is not. */
    static final Comparator<Completion> ORDER = Comparator.comparingInt( Completion::getRelevance ).reversed()
            .thenComparing( Completion::getInputText, String.CASE_INSENSITIVE_ORDER )
            .thenComparing( Completion::getInputText )
            .thenComparing( Completion::toString, Comparator.nullsFirst( Comparator.naturalOrder() ) )
            .thenComparing( c -> c.getClass().getName() );

    private final RSyntaxTextArea textArea;
    private final File packageDir;

    // Made at the first request, on the event dispatch thread
    private JarManager classes;
    private JavaCompletionProvider provider;
    /** Shows the text area's document, with its caret where the name being typed starts. */
    private RSyntaxTextArea atNameStart;

    /** @param packageDir the directory of the package the code is in, or null */
    JavaCompletion( RSyntaxTextArea textArea, File packageDir ) {
        this.textArea = textArea;
        this.packageDir = packageDir;
        JavaClasses.shared(); // read the JDK's classes before they are needed
    }

    /** The part of the name before the caret that has been typed, which a completion replaces. */
    String typed() {
        String text = textArea.getText();
        int caret = textArea.getCaretPosition();
        return text.substring( nameStart( text, caret ), caret );
    }

    /** The completions for the name being typed: those that start with what has been typed, ignoring case. */
    List<Completion> completions() {
        String text = textArea.getText();
        int caret = textArea.getCaretPosition();
        int start = nameStart( text, caret );
        String typed = text.substring( start, caret ).toLowerCase( Locale.ROOT );
        Set<Completion> found = new TreeSet<>(); // drops a class found both by its import and by its name, as the language support does
        try {
            JavaCompletionProvider provider = provider();
            provider.setCompilationUnit( parse( text ) );
            RSyntaxTextArea view = atNameStart();
            view.setCaretPosition( start );
            found.addAll( provider.getCompletions( view ) );
            boolean qualified = start > 0 && text.charAt( start - 1 ) == '.';
            if ( !qualified && !typed.isEmpty() ) {
                // with nothing typed, the language support offers no classes outside the imports
                classes.addCompletions( provider.getDefaultCompletionProvider(), typed, found );
            }
        } catch ( RuntimeException | StackOverflowError e ) {
            logger.debug( "Finding the Java completions failed", e );
            return new ArrayList<>();
        }
        List<Completion> completions = new ArrayList<>();
        for ( Completion c : found ) {
            // templates insert nothing without parameter assistance, which the editor does not use
            if ( !( c instanceof TemplateCompletion ) && c.getInputText().toLowerCase( Locale.ROOT ).startsWith( typed ) ) {
                completions.add( c );
            }
        }
        completions.sort( ORDER );
        return completions;
    }

    /**
     * What choosing a class adds to the text besides its name, so that the name means the class
     * chosen, as Java resolves names: the classes and type parameters of the code itself first,
     * then an import by
     * name, the classes of the code's own package, and the packages imported whole and
     * java.lang. A class the name does not reach gets its import, after the others; a class
     * that another of that name hides is written with its package, as it is in an import
     * statement; a class imported whole that the code's package hides, or that another
     * imported whole makes ambiguous, gets an import by name.
     * For a nested class, written as {@code Outer.Nested}, all this is about its top-level
     * class. Null for completions of anything else, for classes that need nothing or cannot be
     * imported, for a name written after its package, and when the code cannot be read.
     */
    ClassInsertion insertionFor( Completion completion ) {
        String className = qualifiedName( completion );
        if ( className == null ) {
            return null;
        }
        try {
            return insertionFor( className, completion.getReplacementText() );
        } catch ( IOException | RuntimeException | StackOverflowError e ) {
            logger.debug( "No import for {}", className, e );
            return null;
        }
    }

    /**
     * @param className the class with its package, its nested classes after dots too
     * @param written the name the completion writes: the class without its package
     */
    private ClassInsertion insertionFor( String className, String written ) throws IOException {
        // classes of no package cannot be imported or written with it
        if ( written == null || !className.endsWith( "." + written ) ) {
            return null;
        }
        String text = textArea.getText();
        int caret = textArea.getCaretPosition();
        int nameStart = nameStart( text, caret );
        int before = nameStart - 1;
        while ( before >= 0 && Character.isWhitespace( text.charAt( before ) ) ) {
            before--;
        }
        if ( before >= 0 && text.charAt( before ) == '.' ) {
            return null;
        }
        String classPackage = className.substring( 0, className.length() - written.length() - 1 );
        String simpleName = written.indexOf( '.' ) < 0 ? written : written.substring( 0, written.indexOf( '.' ) );
        className = classPackage + "." + simpleName;
        ClassInsertion qualified = new ClassInsertion( -1, "", classPackage + "." );
        if ( text.substring( text.lastIndexOf( '\n', caret - 1 ) + 1, caret ).trim().startsWith( "import " ) ) {
            return qualified;
        }
        if ( namesTypeParameter( text, simpleName ) ) {
            return qualified;
        }
        CompilationUnit code = parse( text );
        for ( int i = 0; i < code.getTypeDeclarationCount(); i++ ) {
            if ( declares( code.getTypeDeclaration( i ), simpleName ) ) {
                return qualified;
            }
        }
        List<ImportDeclaration> imports = new ArrayList<>();
        int importsEnd = -1;
        for ( Iterator<ImportDeclaration> i = code.getImportIterator(); i.hasNext(); ) {
            ImportDeclaration declaration = i.next();
            imports.add( declaration );
            importsEnd = afterSemicolon( text, declaration.getNameEndOffset() );
        }
        // an import by name takes the name, a static one too: it may import a member type
        for ( ImportDeclaration declaration : imports ) {
            String imported = declaration.getName();
            if ( !declaration.isWildcard() && imported.substring( imported.lastIndexOf( '.' ) + 1 ).equals( simpleName ) ) {
                return !declaration.isStatic() && imported.equals( className ) ? null : qualified;
            }
        }
        String codePackage = code.getPackageName() == null ? "" : code.getPackageName();
        if ( classPackage.equals( codePackage ) ) {
            return null;
        }
        // the classes, and the member types of the classes, that are imported whole
        List<String> wholeImports = new ArrayList<>();
        wholeImports.add( "java.lang." + simpleName );
        boolean reached = classPackage.equals( "java.lang" );
        for ( ImportDeclaration declaration : imports ) {
            if ( declaration.isWildcard() ) {
                String imported = declaration.getName();
                String owner = imported.substring( 0, imported.lastIndexOf( '.' ) );
                wholeImports.add( owner + ( declaration.isStatic() ? "$" : "." ) + simpleName );
                reached |= !declaration.isStatic() && owner.equals( classPackage );
            }
        }
        if ( !reached ) {
            return importOf( className, qualified, nameStart, text, code, importsEnd );
        }
        // the code's own package hides what is imported whole; another class imported whole makes the name ambiguous
        boolean taken = classes().getClassEntry( codePackage.isEmpty() ? simpleName : codePackage + "." + simpleName ) != null;
        for ( String other : wholeImports ) {
            taken |= !other.equals( className ) && isPublicClass( other );
        }
        return taken ? importOf( className, qualified, nameStart, text, code, importsEnd ) : null;
    }

    /**
     * The import of the class: after the last import, else after the package, else at the top.
     * Where that is not above the name, the name is written with its package instead.
     *
     * @param importsEnd where the last import ends, or -1 if there is none
     */
    private static ClassInsertion importOf( String className, ClassInsertion qualified, int nameStart, String text,
            CompilationUnit code, int importsEnd ) throws IOException {
        ClassInsertion insertion;
        if ( importsEnd >= 0 ) {
            insertion = new ClassInsertion( importsEnd, "\nimport " + className + ";", "" );
        } else if ( code.getPackage() != null ) {
            insertion = new ClassInsertion( afterSemicolon( text, code.getPackage().getNameEndOffset() ),
                    "\n\nimport " + className + ";", "" );
        } else {
            insertion = new ClassInsertion( 0, "import " + className + ";\n", "" );
        }
        // the import goes in after the name is written, at an offset taken before
        return insertion.importOffset <= nameStart ? insertion : qualified;
    }

    /**
     * Whether the type or one of its member types, at any depth, has this name. Where it is in
     * scope, the name means it; this does not tell where, so a class of the name is written
     * with its package everywhere in the code.
     */
    private static boolean declares( TypeDeclaration type, String simpleName ) {
        if ( simpleName.equals( type.getName() ) ) {
            return true;
        }
        for ( int i = 0; i < type.getChildTypeCount(); i++ ) {
            if ( declares( type.getChildType( i ), simpleName ) ) {
                return true;
            }
        }
        return false;
    }

    /** The tokens before a {@code <} that opens a list of type parameters, other than a class name. */
    private static final Set<String> BEFORE_TYPE_PARAMETERS = Set.of( "{", "}", ";", "public", "protected", "private",
            "static", "final", "abstract", "synchronized", "native", "strictfp", "default" );
    /** The tokens of a list of type parameters other than names. */
    private static final Set<String> IN_TYPE_PARAMETERS = Set.of( "<", ">", ">>", ">>>", ",", "&", ".", "?", "[", "]", "@",
            "extends", "super" );

    /**
     * Whether the code declares a type parameter of this name: in a list after a class name,
     * or before the result of a method.
     */
    private static boolean namesTypeParameter( String text, String simpleName ) throws IOException {
        Scanner scanner = new Scanner( new StringReader( text ) );
        List<Token> tokens = new ArrayList<>();
        for ( Token token = scanner.yylex(); token != null; token = scanner.yylex() ) {
            tokens.add( token );
        }
        for ( int i = 0; i < tokens.size(); i++ ) {
            if ( tokens.get( i ).isType( TokenTypes.OPERATOR_LT ) && opensTypeParameters( tokens, i )
                    && typeParameters( tokens, i ).contains( simpleName ) ) {
                return true;
            }
        }
        return false;
    }

    private static boolean opensTypeParameters( List<Token> tokens, int lt ) {
        if ( lt == 0 ) {
            return false;
        }
        Token before = tokens.get( lt - 1 );
        if ( BEFORE_TYPE_PARAMETERS.contains( before.getLexeme() ) ) {
            return true;
        }
        if ( !before.isIdentifier() || lt < 2 ) {
            return false;
        }
        String keyword = tokens.get( lt - 2 ).getLexeme();
        return keyword.equals( "class" ) || keyword.equals( "interface" ) || keyword.equals( "record" );
    }

    /** The names of the type parameters in the list that opens at {@code lt}, or none if it is not such a list. */
    private static List<String> typeParameters( List<Token> tokens, int lt ) {
        List<String> names = new ArrayList<>();
        int depth = 0;
        boolean name = false;
        for ( int i = lt; i < tokens.size(); i++ ) {
            Token token = tokens.get( i );
            String lexeme = token.getLexeme();
            if ( token.isIdentifier() || token.isBasicType() ) {
                if ( name ) {
                    names.add( lexeme );
                }
                name = false;
                continue;
            }
            if ( !IN_TYPE_PARAMETERS.contains( lexeme ) ) {
                return List.of();
            }
            if ( lexeme.equals( "<" ) ) {
                depth++;
            } else if ( lexeme.startsWith( ">" ) ) {
                depth -= lexeme.length();
                if ( depth <= 0 ) {
                    return depth == 0 ? names : List.of();
                }
            }
            name = depth == 1 && ( lexeme.equals( "<" ) || lexeme.equals( "," ) );
        }
        return List.of();
    }

    /** Whether the classes completion offers have a public one of this binary name. */
    private boolean isPublicClass( String className ) {
        ClassFile found = classes().getClassEntry( className );
        return found != null && ( found.getAccessFlags() & Modifier.PUBLIC ) != 0;
    }

    private JarManager classes() {
        provider();
        return classes;
    }

    /** What choosing a class adds to the text besides its name. */
    static final class ClassInsertion {

        /** Where the import goes, or -1 for none. */
        final int importOffset;
        /** The import statement with the line break that separates it, or empty for none. */
        final String importText;
        /** The package written before the name, with its dot, or empty for none. */
        final String qualifier;

        ClassInsertion( int importOffset, String importText, String qualifier ) {
            this.importOffset = importOffset;
            this.importText = importText;
            this.qualifier = qualifier;
        }
    }

    /** The fully qualified name of the class a completion is for, or null if it is not for a class. */
    static String qualifiedName( Completion completion ) {
        if ( CLASS_NAME == null || !CLASS_COMPLETION.isInstance( completion ) ) {
            return null;
        }
        try {
            return (String) CLASS_NAME.invoke( completion, true );
        } catch ( ReflectiveOperationException | RuntimeException e ) {
            logger.debug( "No class name for {}", completion, e );
            return null;
        }
    }

    /** Whether the completion is one of these: they belong to the language support's providers. */
    boolean provides( Completion completion ) {
        return provider != null && ( completion.getProvider() == provider
                || completion.getProvider() == provider.getDefaultCompletionProvider() );
    }

    /** Stops showing the text area's document. */
    void dispose() {
        if ( atNameStart != null ) {
            atNameStart.setDocument( new RSyntaxDocument( SyntaxConstants.SYNTAX_STYLE_NONE ) );
            atNameStart = null;
        }
    }

    private JavaCompletionProvider provider() {
        if ( provider == null ) {
            classes = JavaClasses.index( packageDir );
            provider = new JavaCompletionProvider( classes );
        }
        return provider;
    }

    private RSyntaxTextArea atNameStart() {
        if ( atNameStart == null ) {
            atNameStart = new RSyntaxTextArea( (RSyntaxDocument) textArea.getDocument() );
        } else if ( atNameStart.getDocument() != textArea.getDocument() ) {
            atNameStart.setDocument( textArea.getDocument() );
        }
        return atNameStart;
    }

    private static CompilationUnit parse( String text ) {
        return new ASTFactory().getCompilationUnit( "Code.java", new Scanner( new StringReader( text ) ) );
    }

    /** The offset after the semicolon that ends a declaration whose name ends at {@code nameEnd}, if it has one. */
    private static int afterSemicolon( String text, int nameEnd ) throws IOException {
        // the next token, past spaces and comments
        Token next = new Scanner( new StringReader( text.substring( nameEnd ) ) ).yylex();
        return next != null && next.isType( TokenTypes.SEPARATOR_SEMICOLON ) ? nameEnd + next.getOffset() + 1 : nameEnd;
    }

    private static int nameStart( String text, int caret ) {
        int start = caret;
        while ( start > 0 && Character.isJavaIdentifierPart( text.charAt( start - 1 ) ) ) {
            start--;
        }
        return start;
    }
}
