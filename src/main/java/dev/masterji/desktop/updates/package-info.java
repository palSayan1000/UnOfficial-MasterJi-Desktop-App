/**
 * Checks stable GitHub releases independently of MasterJi credentials and browser state.
 * {@link dev.masterji.desktop.updates.UpdateChecker} hands the result back to the window thread.
 * Only the Windows adapter can prompt the user or open a release page.
 */
package dev.masterji.desktop.updates;
