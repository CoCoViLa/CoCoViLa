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

import java.awt.*;
import java.awt.event.*;
import java.util.*;

import javax.swing.*;
import javax.swing.text.*;

import ee.ioc.cs.vsle.editor.code.CodeEditor;
import ee.ioc.cs.vsle.editor.code.SpecContext;
import ee.ioc.cs.vsle.event.*;
import ee.ioc.cs.vsle.vclass.VPackage;

/**
 * This class contains only GUI and interacts with ProgrammRunner via
 * ProgramRunnerEvents
 */
public class ProgramTextEditor extends JFrame implements ActionListener, TextEditView {

    private ProgramRunnerFeedbackEventListener m_lst = new ProgramRunnerFeedbackEventListener();

    private JButton computeGoal, runProg, computeAll, propagate, invoke, invokeNew, refreshSpec;
    private JTextArea jta_runResult;
    private CodeEditor specEditor, programEditor;

    private StatusBar statusBar;
    private JPanel progText, specText, runResult;
    private JTextField invokeField;
    private JTabbedPane tabbedPane;
    private JCheckBox propagateOnRunNew;
    private long m_progRunnerID;
    private final SpecContext specContext;

    // the title should be unique for each spec window because it is used as an
    // ID for managing frames
    private String m_title;

    private FontChangeEvent.Listener fontListener = new FontChangeEvent.Listener() {

        @Override
        public void fontChanged( FontChangeEvent e ) {
            if( e.getElement() == RuntimeProperties.Fonts.CODE ) {
                jta_runResult.setFont( e.getFont() );
                specEditor.getTextArea().setFont( e.getFont() );
                programEditor.getTextArea().setFont( e.getFont() );
            }
        }
    };

    private static HashMap<String, JFrame> s_frames = new HashMap<String, JFrame>();

    /**
     * @param pkg the package of the scheme: the specification is checked against it, and
     *        its types and variables are offered for completion
     */
    public ProgramTextEditor( long prunnerID, String title, VPackage pkg ) {

        super( title + " - Specification" );

        s_frames.put( title, this );

        m_title = title;

        specContext = pkg != null ? SpecContext.forPackage( pkg ) : null;

        ProgramRunnerFeedbackEvent.registerListener( m_lst );

        setDefaultCloseOperation( DISPOSE_ON_CLOSE );

        m_progRunnerID = prunnerID;

        setLocationByPlatform( true );

        initUI();

        SwingUtilities.invokeLater( new Runnable() {

            @Override
            public void run() {
                ProgramRunnerEvent evt = new ProgramRunnerEvent( this, m_progRunnerID, ProgramRunnerEvent.REQUEST_SPEC );

                EventSystem.queueEvent( evt );
            }
        } );

    }

    private void initUI() {

        // addComponentListener( new ComponentResizer(
        // ComponentResizer.CARE_FOR_MINIMUM ) );

        tabbedPane = new JTabbedPane();

        specEditor = new CodeEditor( CodeEditor.Content.JAVA, specContext );
        if ( specContext != null ) {
            specEditor.setClassOpener( ( file, newWindow ) -> {
                CodeViewer viewer = new CodeViewer( file, specContext );
                viewer.setLocationRelativeTo( this );
                viewer.open();
            } );
        }

        specText = new JPanel();
        specText.setLayout( new BorderLayout() );
        specText.add( specEditor.getComponent(), BorderLayout.CENTER );
        JToolBar progToolBar = new JToolBar();
        progToolBar.setLayout( new FlowLayout( FlowLayout.LEFT ) );
        computeGoal = new JButton( "Compute goal" );
        computeGoal.addActionListener( this );
        progToolBar.add( computeGoal );
        computeAll = new JButton( "Compute all" );
        computeAll.addActionListener( this );

        progToolBar.add( computeAll );
        progToolBar.add( specEditor.createUndoRedoButtons() );
        refreshSpec = new JButton( "Update from Scheme" );
        refreshSpec.addActionListener( this );
        progToolBar.add( refreshSpec );

        specText.add( progToolBar, BorderLayout.NORTH );
        tabbedPane.addTab( "Specification", specText );

        // the generated program has no specification left to check or complete
        programEditor = new CodeEditor( CodeEditor.Content.JAVA, null );
        JToolBar toolBar = new JToolBar();
        toolBar.setLayout( new FlowLayout( FlowLayout.LEFT ) );
        runProg = new JButton( "Compile & Run" );
        runProg.addActionListener( this );
        toolBar.add( runProg );
        propagateOnRunNew = new JCheckBox( "Propagate", RuntimeProperties.isPropagateValues() );
        propagateOnRunNew.setOpaque( false );
        toolBar.add( propagateOnRunNew );
        toolBar.add( programEditor.createUndoRedoButtons() );

        progText = new JPanel();
        progText.setLayout( new BorderLayout() );
        progText.add( programEditor.getComponent(), BorderLayout.CENTER );
        progText.add( toolBar, BorderLayout.NORTH );

        tabbedPane.addTab( "Program", progText );

        jta_runResult = new JTextArea();
        jta_runResult.setFont( RuntimeProperties.getFont( RuntimeProperties.Fonts.CODE ) );
        JToolBar resultToolBar = new JToolBar();
        propagate = new JButton( "Propagate values" );
        propagate.addActionListener( this );
        resultToolBar.add( propagate );
        invokeNew = new JButton( "Invoke New" );
        invokeNew.addActionListener( this );
        resultToolBar.add( invokeNew );
        invoke = new JButton( "Invoke" );
        invoke.addActionListener( this );
        resultToolBar.add( invoke );
        resultToolBar.add( new JLabel( " Count: " ) );
        invokeField = new JTextField( 4 );
        resultToolBar.add( invokeField );
        resultToolBar.add( Box.createGlue() );
        JScrollPane runResultAreaScrollPane = new JScrollPane( jta_runResult );

        runResultAreaScrollPane.setVerticalScrollBarPolicy( JScrollPane.VERTICAL_SCROLLBAR_ALWAYS );

        runResult = new JPanel();
        runResult.setLayout( new BorderLayout() );
        runResult.add( runResultAreaScrollPane, BorderLayout.CENTER );
        runResult.add( resultToolBar, BorderLayout.NORTH );

        tabbedPane.addTab( "Run results", runResult );

        JPanel contentPane = new JPanel( new BorderLayout() );
        contentPane.setBorder( BorderFactory.createLoweredBevelBorder() );

        contentPane.add( tabbedPane, BorderLayout.CENTER );

        statusBar = new StatusBar();

        contentPane.add( statusBar, BorderLayout.SOUTH );

        // A focused code editor handles Ctrl+F itself; this covers the run results and the toolbars
        JRootPane rootPane = getRootPane();
        rootPane.getInputMap( JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT ).put(
                KeyStroke.getKeyStroke( KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK ), "find" );
        rootPane.getActionMap().put( "find", new AbstractAction() {
            @Override
            public void actionPerformed( ActionEvent e ) {
                CodeEditor editor = getSelectedEditor();
                if ( editor != null ) {
                    editor.showFindDialog();
                } else {
                    TextSearchDialog.showDialog( ProgramTextEditor.this );
                }
            }
        } );

        FontChangeEvent.addFontChangeListener( fontListener );
        
        setContentPane( contentPane );
        validate();
    }

    @Override
    public void dispose() {
        super.dispose();

        s_frames.remove( m_title );

        specEditor.dispose();
        programEditor.dispose();

        if ( m_lst != null ) {
            ProgramRunnerFeedbackEvent.unregisterListener( m_lst );
            m_lst = null;
        }

        FontChangeEvent.removeFontChangeListener( fontListener );
        
        ProgramRunnerEvent event = new ProgramRunnerEvent( this, m_progRunnerID, ProgramRunnerEvent.DESTROY );

        EventSystem.queueEvent( event );

    }

    public static JFrame getFrame( String packageName ) {
        return s_frames.get( packageName );
    }

    @Override
    public void actionPerformed( ActionEvent e ) {

        int op = -1;
        ProgramRunnerEvent evt = null;

        if ( ( e.getSource() == refreshSpec ) ) {

            evt = new ProgramRunnerEvent( this, m_progRunnerID, ProgramRunnerEvent.REQUEST_SPEC );

        } else if ( ( e.getSource() == computeGoal ) || ( e.getSource() == computeAll ) ) {

            op = ( e.getSource() == computeGoal ) ? ProgramRunnerEvent.COMPUTE_GOAL : ProgramRunnerEvent.COMPUTE_ALL;

            evt = new ProgramRunnerEvent( this, m_progRunnerID, op );

            evt.setSpecText( specEditor.getTextArea().getText() );

            evt.setRequestFeedback( true );
        } else if ( ( e.getSource() == runProg ) || ( e.getSource() == invokeNew ) ) {

            op = ProgramRunnerEvent.RUN_NEW;

            if ( propagateOnRunNew.isSelected() ) {
                op |= ProgramRunnerEvent.PROPAGATE;
            }

            evt = new ProgramRunnerEvent( this, m_progRunnerID, op );

            evt.setProgramText( programEditor.getTextArea().getText() );

            evt.setRequestFeedback( true );
        } else if ( e.getSource() == propagate ) {

            op = ProgramRunnerEvent.PROPAGATE;

            evt = new ProgramRunnerEvent( this, m_progRunnerID, op );
        } else if ( e.getSource() == invoke ) {

            op = ProgramRunnerEvent.RUN | ProgramRunnerEvent.PROPAGATE;

            evt = new ProgramRunnerEvent( this, m_progRunnerID, op );

            try {
                evt.setRepeat( Integer.parseInt( invokeField.getText() ) );
            } catch ( NumberFormatException ee ) {
            }

            evt.setRequestFeedback( true );
        }

        if ( evt != null ) {
            EventSystem.queueEvent( evt );
        }
    }

    class ProgramRunnerFeedbackEventListener implements ProgramRunnerFeedbackEvent.Listener {

        @Override
        public void onProgramRunnerFeedbackEvent( final ProgramRunnerFeedbackEvent event ) {

            if ( event.getId() == m_progRunnerID ) {

                final int type = event.getType();

                SwingUtilities.invokeLater( new Runnable() {

                    @Override
                    public void run() {
                        if ( type == ProgramRunnerFeedbackEvent.TEXT_SPECIFICATION ) {

                            specEditor.getTextArea().setText( event.getText() );
                            specEditor.getTextArea().setCaretPosition( 0 );
                            tabbedPane.setSelectedComponent( specText );

                        } else if ( type == ProgramRunnerFeedbackEvent.TEXT_PROGRAM ) {

                            programEditor.getTextArea().setText( event.getText() );
                            programEditor.getTextArea().setCaretPosition( 0 );
                            tabbedPane.setSelectedComponent( progText );

                        } else if ( type == ProgramRunnerFeedbackEvent.TEXT_RESULT ) {

                            jta_runResult.append( event.getText() );
                            jta_runResult.setCaretPosition( jta_runResult.getDocument().getLength() );
                            tabbedPane.setSelectedComponent( runResult );
                        } else if ( type == ProgramRunnerFeedbackEvent.DISPOSE ) {
                            dispose();
                        } else if ( type == ProgramRunnerFeedbackEvent.WORKING ) {

                            boolean enable = !event.isWorking();
                            computeGoal.setEnabled( enable );
                            runProg.setEnabled( enable );
                            computeAll.setEnabled( enable );
                            propagate.setEnabled( enable );
                            invoke.setEnabled( enable );
                            invokeNew.setEnabled( enable );
                            refreshSpec.setEnabled( enable );
                            propagateOnRunNew.setEnabled( enable );

                            statusBar.setWorking( !enable );
                        }

                    }
                } );
            }
        }

    }

    private class StatusBar extends JPanel {

        private JLabel m_lblStatusColor;
        private JLabel m_lblMessage;
        private boolean isWorking = false;

        private StatusBar() {
            setLayout( new BorderLayout( 0, 0 ) );
            setBorder( BorderFactory.createRaisedBevelBorder() );

            JPanel colorPanel = new JPanel( new FlowLayout( FlowLayout.LEFT, 0, 0 ) );
            colorPanel.setBorder( BorderFactory.createLoweredBevelBorder() );

            m_lblStatusColor = new JLabel();
            m_lblStatusColor.setToolTipText( "Left-click here to abort the task." );
            m_lblStatusColor.addMouseListener( new MouseAdapter() {

                @Override
                public void mouseClicked( MouseEvent e ) {
                    if ( isWorking && SwingUtilities.isLeftMouseButton( e ) ) {
                        RunningThreadManager.removeThread( m_progRunnerID, true );
                    }
                }
            } );

            m_lblStatusColor.setPreferredSize( new Dimension( 16, 16 ) );
            m_lblStatusColor.setOpaque( true );
            m_lblStatusColor.setBorder( BorderFactory.createEmptyBorder() );
            m_lblStatusColor.setBackground( Color.green );
            colorPanel.add( m_lblStatusColor );
            add( colorPanel, BorderLayout.WEST );

            JPanel messagePanel = new JPanel( new FlowLayout( FlowLayout.LEFT, 0, 0 ) );
            messagePanel.setBorder( BorderFactory.createLoweredBevelBorder() );
            m_lblMessage = new JLabel( " " );
            m_lblMessage.setPreferredSize( new Dimension( 100, 16 ) );
            messagePanel.add( m_lblMessage );
            add( messagePanel, BorderLayout.CENTER );
        }

        void setWorking( boolean working ) {

            isWorking = working;

            if ( working ) {
                m_lblStatusColor.setBackground( Color.red );
                m_lblMessage.setText( " Working..." );
            } else {
                m_lblStatusColor.setBackground( Color.green );
                m_lblMessage.setText( " " );
            }
        }
    }

    /**
     * Returns the text component in the selected tab.
     */
    @Override
    public JTextComponent getTextComponent() {
        switch (tabbedPane.getSelectedIndex()) {
        case 0:
            return specEditor.getTextArea();
        case 1:
            return programEditor.getTextArea();
        case 2:
            return jta_runResult;
        default:
            return null;
        }
    }

    /**
     * Returns the code editor in the selected tab, or null if the tab has none.
     */
    private CodeEditor getSelectedEditor() {
        switch (tabbedPane.getSelectedIndex()) {
        case 0:
            return specEditor;
        case 1:
            return programEditor;
        default:
            return null;
        }
    }

    /**
     * Returns the root window.
     */
    @Override
    public Window getWindow() {
        return this;
    }

}
