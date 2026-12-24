package com.cburch.logisim.gui.main;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cburch.logisim.circuit.Circuit;
import com.cburch.logisim.circuit.CircuitMutation;
import com.cburch.logisim.circuit.Wire;
import com.cburch.logisim.circuit.WireSet;
import com.cburch.logisim.comp.Component;
import com.cburch.logisim.data.Location;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.file.LogisimFile;
import com.cburch.logisim.gui.generic.BasicZoomModel;
import com.cburch.logisim.gui.generic.CanvasPane;
import com.cburch.logisim.gui.generic.RegTabContent;
import com.cburch.logisim.gui.generic.ZoomControl;
import com.cburch.logisim.gui.generic.ZoomModel;
import com.cburch.logisim.instance.StdAttr;
import com.cburch.logisim.prefs.AppPreferences;
import com.cburch.logisim.proj.Project;
import com.cburch.logisim.std.wiring.Tunnel;
import com.cburch.logisim.tools.AddTool;
import com.cburch.logisim.tools.EditTool;
import com.cburch.logisim.tools.MenuTool;
import com.cburch.logisim.tools.PokeTool;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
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
  void shiftXEntersOnlyTheSelectedSubcircuitInstance() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      final var parent = project.getCircuitState();
      final var child = new Circuit("child", project.getLogisimFile(), project);
      project.getLogisimFile().addCircuit(child);
      final var factory = child.getSubcircuitFactory();
      final var chip = factory.createComponent(Location.create(100, 100, true),
          factory.createAttributeSet());
      final var other = factory.createComponent(Location.create(300, 100, true),
          factory.createAttributeSet());
      final var wire = horizontalWire(200);
      add(chip, other, wire);
      pressShift(KeyEvent.VK_X);
      assertSame(parent, project.getCircuitState());
      canvas.getSelection().add(chip);
      canvas.getSelection().add(other);
      pressShift(KeyEvent.VK_X);
      assertSame(parent, project.getCircuitState());
      click(MouseEvent.BUTTON1, 135, 200);
      pressShift(KeyEvent.VK_H);
      assertTrue(canvas.getFocusedNet().containsWire(wire));
      canvas.getSelection().clear(null);
      canvas.getSelection().add(other);
      final var expected = factory.getSubstate(parent, other);
      pressShift(KeyEvent.VK_X);
      assertSame(expected, project.getCircuitState());
      assertSame(parent, expected.getParentState());
      assertSame(WireSet.EMPTY, canvas.getFocusedNet());
    });
  }

  @Test
  void shiftHTracesTunnelsAndDimsOnlyUnrelatedWires() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      when(project.getFrame().getRegTabContent()).thenReturn(mock(RegTabContent.class));
      final var local = horizontalWire(100);
      final var remote = horizontalWire(200);
      final var unrelated = horizontalWire(300);
      final var symbol = tunnel(100);
      add(symbol, tunnel(200), local, remote, unrelated);
      canvas.getSelection().add(symbol);
      final var normal = renderCanvas();
      pressShift(KeyEvent.VK_H);
      assertTrue(canvas.getFocusedNet().containsWire(local));
      assertTrue(canvas.getFocusedNet().containsWire(remote));
      assertFalse(canvas.getFocusedNet().containsWire(unrelated));
      final var focused = renderCanvas();
      assertNotEquals(normal.getRGB(135, 300), focused.getRGB(135, 300));
      assertNotEquals(focused.getRGB(135, 305), focused.getRGB(135, 300));
      canvas.getSelection().clear(null);
      canvas.getSelection().add(remote);
      assertTrue(canvas.getFocusedNet().containsWire(remote));
      pressShift(KeyEvent.VK_H);
      assertSame(WireSet.EMPTY, canvas.getFocusedNet());
      canvas.setHighlightedWires(canvas.getCircuit().getWireSet(local));
      assertEquals(normal.getRGB(135, 300), renderCanvas().getRGB(135, 300));
    });
  }

  @Test
  void shiftHPrefersUniqueOutputAndClearsOnEscapeOrEdits() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      final var factory = gate.getFactory();
      final var component = factory.createComponent(Location.create(100, 100, true),
          factory.createAttributeSet());
      final var first = component.getEnd(1).getLocation();
      final var second = component.getEnd(2).getLocation();
      final var input = Wire.create(first.translate(-50, 0), first);
      final var other = Wire.create(second.translate(-50, 0), second);
      final var output = horizontalWire(100);
      add(component, input, other);
      canvas.getSelection().add(component);
      pressShift(KeyEvent.VK_X);
      pressShift(KeyEvent.VK_H);
      assertSame(WireSet.EMPTY, canvas.getFocusedNet());
      add(output);
      pressShift(KeyEvent.VK_H);
      assertTrue(canvas.getFocusedNet().containsWire(output));
      assertFalse(canvas.getFocusedNet().containsWire(input));
      press(KeyEvent.VK_ESCAPE, 0);
      assertSame(WireSet.EMPTY, canvas.getFocusedNet());
      pressShift(KeyEvent.VK_H);
      assertTrue(canvas.getFocusedNet().containsWire(output));
      final var remove = new CircuitMutation(canvas.getCircuit());
      remove.remove(output);
      remove.execute();
      assertSame(WireSet.EMPTY, canvas.getFocusedNet());
    });
  }

  private void add(Component... components) {
    final var mutation = new CircuitMutation(canvas.getCircuit());
    for (final var component : components) mutation.add(component);
    mutation.execute();
  }

  private static Component tunnel(int top) {
    final var attrs = Tunnel.FACTORY.createAttributeSet();
    attrs.setValue(StdAttr.LABEL, "DATA");
    return Tunnel.FACTORY.createComponent(Location.create(100, top, true), attrs);
  }

  private static Wire horizontalWire(int top) {
    return Wire.create(Location.create(100, top, true), Location.create(200, top, true));
  }

  private BufferedImage renderCanvas() {
    final var image = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
    final var graphics = image.createGraphics();
    try {
      graphics.setClip(0, 0, image.getWidth(), image.getHeight());
      canvas.paintComponent(graphics);
      return image;
    } finally {
      graphics.dispose();
    }
  }

  private void pressShift(int key) {
    press(key, KeyEvent.SHIFT_DOWN_MASK);
  }

  private void press(int key, int modifiers) {
    final var event = new KeyEvent(canvas, KeyEvent.KEY_PRESSED, 0, modifiers, key,
        KeyEvent.CHAR_UNDEFINED);
    for (final var listener : canvas.getKeyListeners()) listener.keyPressed(event);
    assertTrue(event.isConsumed());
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
