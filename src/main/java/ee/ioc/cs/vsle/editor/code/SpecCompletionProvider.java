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
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import javax.swing.text.JTextComponent;

import org.fife.ui.autocomplete.AbstractCompletion;
import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.CompletionCellRenderer;
import org.fife.ui.autocomplete.DefaultCompletionProvider;
import org.fife.ui.autocomplete.VariableCompletion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Offers {@link SpecCompletions} in a popup: on Ctrl+Space, and by itself after a dot in
 * specification text.
 * <p>
 * The popup asks for the completions on the event dispatch thread, again on every key typed
 * while it is open. Finding them can take a large specification a few hundred milliseconds
 * to parse, so they are kept for the place they were found for, which typing more of the
 * name does not change, while the popup shows them; and when a dot is typed they are found
 * on a background thread while the popup waits for its delay. Once the popup closes they are
 * found again: the classes they come from may have changed.
 */
final class SpecCompletionProvider extends DefaultCompletionProvider {

    private static final Logger logger = LoggerFactory.getLogger( SpecCompletionProvider.class );

    /** How long candidates found without a popup showing them are kept: past the popup's delay. */
    private static final long KEPT_NANOS = TimeUnit.SECONDS.toNanos( 2 );

    /** Shared by all editors: the completions are found only after a dot, one place at a time. */
    private static final ExecutorService FINDER = Executors.newSingleThreadExecutor( r -> {
        Thread t = new Thread( r, "Specification completion" );
        t.setDaemon( true );
        return t;
    } );

    private final CodeEditor.Content content;
    private final SpecContext context;
    private final BiFunction<SpecCompletions.Request, SpecContext, List<SpecCompletions.Item>> finder;

    // Confined to the event dispatch thread: the place the candidates are for, the candidates,
    // which may still be being found, and when they were asked for
    private SpecCompletions.Request place;
    private Future<List<SpecCompletions.Item>> candidates;
    private long askedAt;
    private BooleanSupplier popupVisible = () -> false;
    private LongSupplier clock = System::nanoTime;

    SpecCompletionProvider( CodeEditor.Content content, SpecContext context ) {
        this( content, context, SpecCompletions::candidates );
    }

    /** @param finder finds the candidates for a place, for tests to watch */
    SpecCompletionProvider( CodeEditor.Content content, SpecContext context,
            BiFunction<SpecCompletions.Request, SpecContext, List<SpecCompletions.Item>> finder ) {
        this.content = content;
        this.context = context;
        this.finder = finder;
        setAutoActivationRules( false, "." );
        // shows "name : type" for variables and "name - kind" for the rest
        setListCellRenderer( new CompletionCellRenderer() );
    }

    static AutoCompletion install( JTextComponent textArea, CodeEditor.Content content, SpecContext context ) {
        SpecCompletionProvider provider = new SpecCompletionProvider( content, context );
        AutoCompletion completion = new FittedAutoCompletion( provider );
        provider.setPopupVisible( completion::isPopupVisible );
        completion.setAutoActivationEnabled( true );
        completion.setAutoActivationDelay( 300 );
        completion.setParameterAssistanceEnabled( false );
        completion.install( textArea );
        return completion;
    }

    @Override
    protected List<Completion> getCompletionsImpl( JTextComponent comp ) {
        SpecCompletions.Request request = SpecCompletions.request( comp.getText(), comp.getCaretPosition(), content );
        if ( request == null ) {
            return new ArrayList<>(); // AutoComplete sorts the list it is given
        }
        if ( !hasCandidatesFor( request ) ) {
            forget();
            place = request;
            askedAt = clock.getAsLong();
            candidates = CompletableFuture.completedFuture( find( request ) );
        }
        List<Completion> completions = new ArrayList<>();
        for ( SpecCompletions.Item item : SpecCompletions.matching( await( candidates ), request ) ) {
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

    /** @param visible whether the popup is showing, which keeps the candidates it shows */
    void setPopupVisible( BooleanSupplier visible ) {
        popupVisible = visible;
    }

    /** @param nanos the time in nanoseconds, for tests */
    void setClock( LongSupplier nanos ) {
        clock = nanos;
    }

    /**
     * Whether the candidates kept are those of the request's place, and still current: shown
     * by the popup, or found only a moment ago.
     */
    private boolean hasCandidatesFor( SpecCompletions.Request request ) {
        return request.hasSameCandidates( place )
                && ( popupVisible.getAsBoolean() || clock.getAsLong() - askedAt <= KEPT_NANOS );
    }

    private void forget() {
        if ( candidates != null ) {
            candidates.cancel( false );
        }
        place = null;
        candidates = null;
    }

    private List<SpecCompletions.Item> find( SpecCompletions.Request request ) {
        try {
            return finder.apply( request, context );
        } catch ( RuntimeException | StackOverflowError e ) {
            logger.debug( "Finding the completions failed", e );
            return List.of();
        }
    }

    private static List<SpecCompletions.Item> await( Future<List<SpecCompletions.Item>> found ) {
        try {
            return found.get();
        } catch ( InterruptedException e ) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch ( ExecutionException | CancellationException e ) {
            return List.of();
        }
    }

    /**
     * The characters of the name being typed, which a chosen completion replaces: the same as
     * {@link SpecCompletions} takes as the typed part, so that a name with '$' is replaced whole.
     */
    @Override
    protected boolean isValidChar( char ch ) {
        return Character.isJavaIdentifierPart( ch );
    }

    /** Called when a character is typed at {@code offs}: the popup opens after a delay if this is true. */
    @Override
    public boolean isAutoActivateOkay( JTextComponent tc, int offs ) {
        if ( !super.isAutoActivateOkay( tc, offs ) ) {
            return false;
        }
        SpecCompletions.Request request = SpecCompletions.request( tc.getText(), offs + 1, content );
        if ( request == null ) {
            return false;
        }
        if ( !hasCandidatesFor( request ) ) {
            forget();
            place = request;
            askedAt = clock.getAsLong();
            candidates = FINDER.submit( () -> find( request ) );
        }
        return true;
    }

    @Override
    public List<Completion> getCompletionsAt( JTextComponent tc, Point p ) {
        return null; // no tooltips for words already in the text
    }
}
