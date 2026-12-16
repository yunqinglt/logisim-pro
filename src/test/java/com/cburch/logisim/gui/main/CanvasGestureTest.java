package com.cburch.logisim.gui.main;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cburch.logisim.data.Location;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.gui.generic.BasicZoomModel;
import com.cburch.logisim.gui.generic.CanvasPane;
import com.cburch.logisim.gui.generic.ZoomControl;
import com.cburch.logisim.gui.generic.ZoomModel;
import com.cburch.logisim.prefs.AppPreferences;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.tools.AddTool;
import com.cburch.logisim.tools.EditTool;
import com.cburch.logisim.tools.MenuTool;
import com.cburch.logisim.tools.PokeTool;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CanvasGestureTest {
  private final String afterAdd = AppPreferences.ADD_AFTER.get();
  private Project project;
  private Canvas canvas;
  private AddTool gate;
  private ZoomModel zoom;

  @BeforeEach
  void setUp() throws Exception {
    AppPreferences.ADD_AFTER.set(AppPreferences.ADD_AFTER_UNCHANGED);
    try (final var template = getClass().getResourceAsStream("/resources/logisim/default.templ")) {
      project = new Project(LogisimFile.load(template, new Loader(null)));
      project.getCurrentCircuit().setProject(project);
    }
    SwingUtilities.invokeAndWait(() -> {
      canvas = new Canvas(project);
      final var frame = mock(Frame.class);
      when(frame.getCanvas()).thenReturn(canvas);
      project.setFrame(frame, 0);
      final var pane = new CanvasPane(canvas);
      zoom = new BasicZoomModel(AppPreferences.LAYOUT_SHOW_GRID, AppPreferences.LAYOUT_ZOOM,
          List.of(50.0, 100.0, 200.0), pane);
      zoom.setZoomFactor(1.0);
      pane.setZoomModel(zoom);
      when(frame.getZoomModel()).thenReturn(zoom);
      when(frame.getZoomControl()).thenReturn(new ZoomControl(zoom, canvas));
      pane.setSize(600, 400);
      pane.doLayout();
      canvas.computeSize(true);
      pane.doLayout();
      pane.getViewport().doLayout();
      project.setTool(project.getDefaultTool());
      gate = (AddTool) project.getLogisimFile().getLibrary("Gates").getTool("AND Gate");
    });
  }

  @AfterEach
  void tearDown() throws Exception {
    AppPreferences.ADD_AFTER.set(afterAdd);
    SwingUtilities.invokeAndWait(canvas::closeCanvas);
    project.getSimulator().shutDown();
  }

  @Test
  void placesRepeatedlyThenRestoresEditingAndContextMenu() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      final var edit = assertInstanceOf(EditTool.class, project.getTool());
      final var menu = mock(MenuTool.class);
      project.getOptions().getMouseMappings().setToolFor(MouseEvent.BUTTON3_DOWN_MASK, menu);
      project.setTool(gate);
      click(MouseEvent.BUTTON1, 150, 100);
      click(MouseEvent.BUTTON1, 250, 100);
      assertSame(gate, project.getTool());
      click(MouseEvent.BUTTON3, 130, 100);
      assertSame(edit, project.getTool());
      assertEquals(2, canvas.getCircuit().getNonWires().size());
      verify(menu, never()).mousePressed(eq(canvas), any(), any());
      click(MouseEvent.BUTTON3, 130, 100);
      verify(menu).mousePressed(eq(canvas), any(), any());
      assertSame(edit, project.getTool());
    });
  }

  @Test
  void contextMenuCanCaptureReleasesWithoutBlockingFurtherGestures() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      project.setTool(gate);
      click(MouseEvent.BUTTON1, 150, 100);
      click(MouseEvent.BUTTON3, 130, 100);
      final var edit = project.getTool();
      final var menu = mock(MenuTool.class);
      project.getOptions().getMouseMappings().setToolFor(MouseEvent.BUTTON3_DOWN_MASK, menu);

      for (int press = 0; press < 10; press++) {
        click(MouseEvent.BUTTON1, 130, 100);
        assertEquals(1, canvas.getSelection().getComponents().size());
        send(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON3, 130, 100);
        click(MouseEvent.BUTTON1, 60, 40);
        assertEquals(0, canvas.getSelection().getComponents().size());
      }
      verify(menu, times(10)).mousePressed(eq(canvas), any(), any());
      assertNull(canvas.getDragTool());
      assertSame(edit, project.getTool());
      drag(MouseEvent.BUTTON1, 60, 40, 190, 160);
      assertEquals(1, canvas.getSelection().getComponents().size());
      drag(MouseEvent.BUTTON2, 300, 200, 225, 150);
      assertEquals(75, canvas.getHorizontalScrollBar());
      assertEquals(50, canvas.getVerticalScrollBar());
    });
  }

  @Test
  void controlClickTogglesSelectionEvenWithLegacyMenuMapping() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      project.setTool(gate);
      click(MouseEvent.BUTTON1, 150, 100);
      click(MouseEvent.BUTTON1, 250, 100);
      click(MouseEvent.BUTTON3, 130, 100);
      final var mappings = project.getOptions().getMouseMappings();
      final var controlClick = MouseEvent.CTRL_DOWN_MASK | MouseEvent.BUTTON1_DOWN_MASK;
      assertNull(mappings.getToolFor(controlClick));
      click(MouseEvent.BUTTON1, 130, 100);
      click(MouseEvent.BUTTON1, 230, 100, MouseEvent.CTRL_DOWN_MASK);
      assertEquals(2, canvas.getSelection().getComponents().size());

      final var menu = mock(MenuTool.class);
      mappings.setToolFor(controlClick, menu);
      click(MouseEvent.BUTTON1, 130, 100, MouseEvent.CTRL_DOWN_MASK);
      final var selected = canvas.getSelection().getComponents();
      assertEquals(1, selected.size());
      assertEquals(Location.create(250, 100, true), selected.iterator().next().getLocation());
      click(MouseEvent.BUTTON1, 130, 100, MouseEvent.CTRL_DOWN_MASK);
      assertEquals(2, canvas.getSelection().getComponents().size());
      verify(menu, never()).mousePressed(eq(canvas), any(), any());
      click(MouseEvent.BUTTON1, 230, 100, MouseEvent.SHIFT_DOWN_MASK);
      assertEquals(1, canvas.getSelection().getComponents().size());
    });
  }

  @Test
  void rightClickCancelsBeforeFirstPlacement() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      project.setTool(gate);
      click(MouseEvent.BUTTON3, 150, 100);
      assertInstanceOf(EditTool.class, project.getTool());
      assertEquals(0, canvas.getCircuit().getNonWires().size());
    });
  }

  @Test
  void wheelZoomsAroundThePointer() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      canvas.dispatchEvent(new MouseWheelEvent(canvas, MouseEvent.MOUSE_WHEEL, 0, 0, 150, 100,
          0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, -1));
      assertEquals(2.0, zoom.getZoomFactor());
      assertEquals(150, canvas.getHorizontalScrollBar());
      assertEquals(100, canvas.getVerticalScrollBar());
    });
  }

  @Test
  void leftDragSelectsAndMovesComponents() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      project.setTool(gate);
      click(MouseEvent.BUTTON1, 150, 100);
      click(MouseEvent.BUTTON3, 150, 100);
      drag(MouseEvent.BUTTON1, 60, 40, 190, 160);
      assertEquals(1, canvas.getSelection().getComponents().size());
      drag(MouseEvent.BUTTON1, 130, 100, 170, 120);
      final var moved = canvas.getCircuit().getNonWires().iterator().next();
      assertEquals(Location.create(190, 120, true), moved.getLocation());
    });
  }

  @Test
  void middleDragPansInScreenPixelsWithoutPokingOrEndingPlacement() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      final var poke = mock(PokeTool.class);
      project.getOptions().getMouseMappings().setToolFor(MouseEvent.BUTTON2_DOWN_MASK, poke);
      zoom.setZoomFactor(2.0);
      canvas.setScrollBar(0, 0);
      project.setTool(gate);
      drag(MouseEvent.BUTTON2, 300, 200, 225, 150);
      assertEquals(75, canvas.getHorizontalScrollBar());
      assertEquals(50, canvas.getVerticalScrollBar());
      verify(poke, never()).mousePressed(eq(canvas), any(), any());
      assertSame(gate, project.getTool());
      assertEquals(0, canvas.getCircuit().getNonWires().size());
      click(MouseEvent.BUTTON1, 320, 200);
      assertEquals(1, canvas.getCircuit().getNonWires().size());
    });
  }

  private void click(int button, int left, int top) {
    click(button, left, top, 0);
  }

  private void click(int button, int left, int top, int keys) {
    send(MouseEvent.MOUSE_PRESSED, button, left, top, keys);
    send(MouseEvent.MOUSE_RELEASED, button, left, top, keys);
  }

  private void drag(int button, int fromX, int fromY, int toX, int toY) {
    send(MouseEvent.MOUSE_PRESSED, button, fromX, fromY);
    send(MouseEvent.MOUSE_DRAGGED, button, toX, toY);
    send(MouseEvent.MOUSE_RELEASED, button, toX, toY);
  }

  private void send(int type, int button, int left, int top) {
    send(type, button, left, top, 0);
  }

  private void send(int type, int button, int left, int top, int keys) {
    final var modifiers = type == MouseEvent.MOUSE_RELEASED ? keys : keys | MouseEvent.getMaskForButton(button);
    final var changed = type == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : button;
    canvas.dispatchEvent(
        new MouseEvent(canvas, type, 0, modifiers, left, top, left, top, 1, false, changed));
  }
}
