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

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import javax.swing.text.Document;
import javax.swing.text.JTextComponent;

import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.CompletionProviderBase;
import org.fife.ui.autocomplete.ParameterizedCompletion;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;

/**
 * The completions of the code editor: in a specification, those of
 * {@link SpecCompletionProvider}; in the Java code around it, those of {@link JavaCompletion};
 * in comments and strings, none. Both open by themselves after a dot, and on Ctrl+Space.
 */
final class CodeCompletionProvider extends CompletionProviderBase {

    private enum Place {
        SPECIFICATION, JAVA, NEITHER
    }

    private final CodeEditor.Content content;
    private final SpecCompletionProvider spec;
    private final JavaCompletion java;
    private final CompletionRenderer renderer = new CompletionRenderer();

    /**
     * @param context the package of the text: without it, specifications have no completions
     */
    CodeCompletionProvider( RSyntaxTextArea textArea, CodeEditor.Content content, SpecContext context ) {
        this.content = content;
        spec = context == null ? null : new SpecCompletionProvider( content, context );
        java = content == CodeEditor.Content.JAVA
                ? new JavaCompletion( textArea, context == null ? null : context.getDir() ) : null;
        setAutoActivationRules( false, "." );
    }

    /** Whether the editor has anything to complete: specifications of a package, or Java code. */
    static boolean hasCompletions( CodeEditor.Content content, SpecContext context ) {
        return context != null || content == CodeEditor.Content.JAVA;
    }

    /** Shows the completions in a popup: by itself after a dot, and on Ctrl+Space. */
    AutoCompletion install( JTextComponent textArea ) {
        AutoCompletion completion = new Popup();
        // the popup draws a row with the renderer of the provider the completion is from, and
        // with this one when that has none, as neither the specification's nor the Java
        // code's has
        completion.setListCellRenderer( renderer );
        if ( spec != null ) {
            spec.setPopupVisible( completion::isPopupVisible );
        }
        completion.setAutoActivationEnabled( true );
        completion.setAutoActivationDelay( 300 );
        completion.setParameterAssistanceEnabled( false );
        completion.install( textArea );
        return completion;
    }

    /** Lets go of the text area. */
    void dispose() {
        if ( java != null ) {
            java.dispose();
        }
    }

    /** The renderer of the rows of the popup. */
    CompletionRenderer getRenderer() {
        return renderer;
    }

    /** Whether the completion is one this provider gave: its own, or one of the specification's or the Java code's. */
    boolean provides( Completion completion ) {
        return completion.getProvider() == this || spec != null && completion.getProvider() == spec
                || java != null && java.provides( completion );
    }

    /** The completions at the caret, sorted already: not again by the comparison of the completions. */
    @Override
    public List<Completion> getCompletions( JTextComponent comp ) {
        return getCompletionsImpl( comp );
    }

    @Override
    protected List<Completion> getCompletionsImpl( JTextComponent comp ) {
        switch ( placeOf( comp.getText(), comp.getCaretPosition() ) ) {
        case SPECIFICATION:
            return spec.getCompletions( comp );
        case JAVA:
            return java.completions();
        default:
            return new ArrayList<>(); // AutoComplete may sort the list it is given
        }
    }

    /** @return null where nothing is completed, which keeps the popup from opening */
    @Override
    public String getAlreadyEnteredText( JTextComponent comp ) {
        switch ( placeOf( comp.getText(), comp.getCaretPosition() ) ) {
        case SPECIFICATION:
            return spec.getAlreadyEnteredText( comp );
        case JAVA:
            return java.typed();
        default:
            return null;
        }
    }

    /** Called when a character is typed at {@code offs}: the popup opens after a delay if this is true. */
    @Override
    public boolean isAutoActivateOkay( JTextComponent tc, int offs ) {
        switch ( placeOf( tc.getText(), offs + 1 ) ) {
        case SPECIFICATION:
            return spec.isAutoActivateOkay( tc, offs );
        case JAVA:
            return super.isAutoActivateOkay( tc, offs );
        default:
            return false;
        }
    }

    @Override
    public List<Completion> getCompletionsAt( JTextComponent tc, Point p ) {
        return null; // no tooltips for words already in the text
    }

    @Override
    public List<ParameterizedCompletion> getParameterizedCompletions( JTextComponent tc ) {
        return null; // no parameter assistance
    }

    /**
     * The popup of the completions. A class chosen in Java code comes with its import, or its
     * package where another import takes its name; undoing the completion undoes both.
     */
    final class Popup extends FittedAutoCompletion {

        private String qualifier = "";

        Popup() {
            super( CodeCompletionProvider.this );
        }

        @Override
        protected void insertCompletion( Completion c, boolean typedParamListStartChar ) {
            JavaCompletion.ClassInsertion insertion = java == null ? null : java.insertionFor( c );
            if ( insertion == null || insertion.importText.isEmpty() ) {
                qualifier = insertion == null ? "" : insertion.qualifier;
                try {
                    super.insertCompletion( c, typedParamListStartChar );
                } finally {
                    qualifier = "";
                }
                return;
            }
            RSyntaxTextArea textArea = (RSyntaxTextArea) getTextComponent();
            textArea.beginAtomicEdit();
            try {
                super.insertCompletion( c, typedParamListStartChar );
                // the import is above the name, so the name stays where it was written
                textArea.insert( insertion.importText, insertion.importOffset );
            } finally {
                textArea.endAtomicEdit();
            }
        }

        @Override
        protected String getReplacementText( Completion c, Document doc, int start, int len ) {
            return qualifier + super.getReplacementText( c, doc, start, len );
        }
    }

    private Place placeOf( String text, int offset ) {
        if ( offset > text.length() ) {
            return Place.NEITHER;
        }
        if ( spec != null && SpecCompletions.isInSpecification( text, offset, content ) ) {
            return Place.SPECIFICATION;
        }
        if ( java != null && SpecCompletions.isInJavaCode( text, offset, content ) ) {
            return Place.JAVA;
        }
        return Place.NEITHER;
    }
}
