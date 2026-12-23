package net.tfminecraft.dowsing.managers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import net.tfminecraft.dowsing.enums.ConfirmType;
import net.tfminecraft.dowsing.managers.NodeMenu.Kind;
import net.tfminecraft.dowsing.objects.Node;
import net.tfminecraft.dowsing.objects.NodeBlock;
import net.tfminecraft.dowsing.objects.NodeSlot;
import net.tfminecraft.dowsing.testsupport.Said;

class NodeRefundMenuTest {
	private NodeManager manager;
	private Node node;
	private Player player;
	private InventoryClickEvent click;
	private InventoryView view;
	private Inventory top;

	@BeforeEach
	void setUp() {
		manager = new NodeManager();
		node = mock(Node.class);
		player = mock(Player.class);
		click = mock(InventoryClickEvent.class);
		view = mock(InventoryView.class);
		NodeBlock block = mock(NodeBlock.class);
		when(node.getBlock()).thenReturn(block);
		when(block.getResource()).thenReturn("Iron");
		when(node.hasGuild()).thenReturn(true);
		when(node.hasPendingRefund()).thenReturn(true);
		when(node.getIsActive()).thenReturn(false);
		when(player.hasPermission("dowsing.admin")).thenReturn(true);
		when(click.getWhoClicked()).thenReturn(player);
		when(click.getView()).thenReturn(view);
		top = mock(Inventory.class);
		show(Kind.NODE);
		when(click.getClickedInventory()).thenReturn(top);
		when(view.getTopInventory()).thenReturn(top);
		manager.currentNode.put(player, node);
		NodeManager.nodes.add(node);
	}

	private void show(Kind kind) {
		NodeMenu menu = mock(NodeMenu.class);
		when(menu.is(kind)).thenReturn(true);
		when(top.getHolder(false)).thenReturn(menu);
	}

	@AfterEach
	void tearDown() {
		NodeManager.nodes.remove(node);
	}

	@ParameterizedTest
	@EnumSource(value = Kind.class, names = {"NODE", "TYPE", "SLOT", "CONFIRM"})
	void lowerInventoryClicksCannotTriggerNodeActions(Kind menu) {
		NodeSlot slot = mock(NodeSlot.class);
		when(slot.getId()).thenReturn("fuel");
		manager.currentSlot.put(player, slot);
		show(menu);
		when(click.getSlot()).thenReturn(17);
		when(click.getClickedInventory()).thenReturn(mock(Inventory.class));

		manager.invenClick(click);

		verify(click).setCancelled(true);
		verify(node, never()).deActivate();
		verify(node, never()).activate();
		verify(node, never()).update();
		verify(node, never()).breakNode();
		Said.nothing(player);
	}

	@ParameterizedTest
	@ValueSource(ints = {6, 8, 9, 18, 24, 26, 10})
	void pendingRefundBlocksMainMenuChanges(int slot) {
		when(click.getSlot()).thenReturn(slot);

		manager.invenClick(click);

		verify(click).setCancelled(true);
		Said.said(player, "Retry Refund");
		verify(node, never()).setGuild(any());
		verify(node, never()).breakNode();
		verify(node, never()).activate();
	}

	@ParameterizedTest
	@EnumSource(value = ConfirmType.class, names = {"DELETE_NODE", "CHANGE_TYPE"})
	void pendingRefundBlocksStaleConfirmation(ConfirmType action) {
		manager.confirmClick(player, node, action);

		Said.said(player, "Retry Refund");
		verify(node, never()).breakNode();
		verify(node, never()).setCurrentType(any());
	}

	@ParameterizedTest
	@EnumSource(value = Kind.class, names = {"TYPE", "SLOT"})
	void pendingRefundBlocksAlreadyOpenSubmenus(Kind menu) {
		NodeSlot slot = mock(NodeSlot.class);
		when(slot.getId()).thenReturn("fuel");
		manager.currentSlot.put(player, slot);
		show(menu);

		manager.invenClick(click);

		verify(click).setCancelled(true);
		Said.said(player, "Retry Refund");
		verify(slot, never()).setActivePm(any());
	}

	@Test
	void statusButtonRetriesRefundWithoutActivating() {
		when(click.getSlot()).thenReturn(17);

		manager.invenClick(click);

		verify(node).deActivate();
		verify(node, never()).activate();
		Said.said(player, "Refund still pending");
	}

	@Test
	void successfulRetryLeavesNodeInactive() {
		when(click.getSlot()).thenReturn(17);
		when(node.hasPendingRefund()).thenReturn(true, false);

		manager.invenClick(click);

		verify(node).deActivate();
		verify(node, never()).activate();
		Said.said(player, "Refund complete");
	}

	@Test
	void statusButtonStillActivatesWhenNoRefundIsPending() {
		when(click.getSlot()).thenReturn(17);
		when(node.hasPendingRefund()).thenReturn(false);
		// Stop at the production boundary before Bukkit's server-backed sound registry is needed.
		RuntimeException activationReached = new RuntimeException("Activation reached");
		doThrow(activationReached).when(node).activate();

		assertSame(activationReached, assertThrows(RuntimeException.class, () -> manager.invenClick(click)));

		verify(node).activate();
		verify(node, never()).deActivate();
		Said.nothing(player);
	}
}
