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

import javax.swing.text.JTextComponent;

import org.fife.ui.autocomplete.AbstractCompletion;
import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.CompletionCellRenderer;
import org.fife.ui.autocomplete.DefaultCompletionProvider;
import org.fife.ui.autocomplete.VariableCompletion;

/**
 * Offers {@link SpecCompletions} in a popup: on Ctrl+Space, and by itself after a dot in
 * specification text.
 */
final class SpecCompletionProvider extends DefaultCompletionProvider {

    private final CodeEditor.Content content;
    private final SpecContext context;

    SpecCompletionProvider( CodeEditor.Content content, SpecContext context ) {
        this.content = content;
        this.context = context;
        setAutoActivationRules( false, "." );
        // shows "name : type" for variables and "name - kind" for the rest
        setListCellRenderer( new CompletionCellRenderer() );
    }

    static AutoCompletion install( JTextComponent textArea, CodeEditor.Content content, SpecContext context ) {
        AutoCompletion completion = new AutoCompletion( new SpecCompletionProvider( content, context ) );
        completion.setAutoActivationEnabled( true );
        completion.setAutoActivationDelay( 300 );
        completion.setParameterAssistanceEnabled( false );
        completion.install( textArea );
        return completion;
    }

    @Override
    protected List<Completion> getCompletionsImpl( JTextComponent comp ) {
        List<Completion> completions = new ArrayList<>();
        for ( SpecCompletions.Item item : SpecCompletions.at( comp.getText(), comp.getCaretPosition(), content, context ) ) {
            AbstractCompletion completion;
            switch ( item.getKind() ) {
            case VARIABLE:
                completion = new VariableCompletion( this, item.getName(), item.getDetail() );
                completion.setRelevance( 3 );
                break;
            case TYPE:
                completion = new BasicCompletion( this, item.getName(), item.getDetail() );
                completion.setRelevance( 2 );
                break;
            default:
                completion = new BasicCompletion( this, item.getName(), item.getDetail() );
                completion.setRelevance( 1 );
            }
            completions.add( completion );
        }
        return completions;
    }

    /**
     * The characters of the name being typed, which a chosen completion replaces: the same as
     * {@link SpecCompletions} takes as the typed part, so that a name with '$' is replaced whole.
     */
    @Override
    protected boolean isValidChar( char ch ) {
        return Character.isJavaIdentifierPart( ch );
    }

    @Override
    public boolean isAutoActivateOkay( JTextComponent tc, int offs ) {
        return super.isAutoActivateOkay( tc, offs )
                && SpecCompletions.isInSpecification( tc.getText(), offs + 1, content );
    }

    @Override
    public List<Completion> getCompletionsAt( JTextComponent tc, Point p ) {
        return null; // no tooltips for words already in the text
    }
}
