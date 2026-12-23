import { useEffect } from "react";

/**
 * Handles Android system back button, hardware back navigation,
 * and edge swipe gestures for web app modals, dialogs, and sheets.
 * Pushes a history state when open and intercepts popstate to close smoothly.
 */
export function useBackHandler(
  isOpen: boolean,
  onClose: () => void,
  modalKey = "modal"
) {
  useEffect(() => {
    if (!isOpen) return;

    const stateKey = `maqi_${modalKey}_${Date.now()}`;
    // Push temporary state so Android back button triggers popstate instead of exiting
    window.history.pushState({ [modalKey]: stateKey }, "");

    let closedByPop = false;

    const handlePopState = () => {
      closedByPop = true;
      onClose();
    };

    window.addEventListener("popstate", handlePopState);

    return () => {
      window.removeEventListener("popstate", handlePopState);
      // If modal was dismissed via UI (Back button or X), cleanly remove the history entry
      if (!closedByPop && window.history.state?.[modalKey] === stateKey) {
        window.history.back();
      }
    };
  }, [isOpen, onClose, modalKey]);
}
