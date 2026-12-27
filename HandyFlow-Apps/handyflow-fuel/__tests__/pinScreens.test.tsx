import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react-native";
import { ChoosePinScreen, PinSignInScreen, RegisterScreen } from "@/screens/PinScreens";

const mockAuth: Record<string, unknown> = {};
jest.mock("@/auth/AuthContext", () => ({ useAuth: () => mockAuth }));

beforeEach(() => {
  Object.assign(mockAuth, { notice: null, expired: false, people: [], phone: { company: "Zeta Fuels", shared: false, staffNo: "D-1" }, registerPhone: jest.fn(async () => undefined), signInWithPin: jest.fn(async () => undefined), changePin: jest.fn(async () => undefined), signOut: jest.fn() });
});

describe("PIN screens", () => {
  it("registers a phone with a whole code only, and keeps the way in by email", async () => {
    const email = jest.fn();
    await render(<RegisterScreen onEmail={email} />);
    await fireEvent.changeText(screen.getByLabelText("Code"), "ABCD");
    expect(screen.getByRole("button", { name: "Register this phone" })).toBeDisabled();
    await fireEvent.changeText(screen.getByLabelText("Code"), "abcd-2345");
    await fireEvent.press(screen.getByRole("button", { name: "Register this phone" }));
    expect(mockAuth.registerPhone).toHaveBeenCalledWith("abcd-2345");
    await fireEvent.press(screen.getByRole("button", { name: "Sign in with email" }));
    expect(email).toHaveBeenCalled();
  });

  it("knows whose phone it is, and says why it did not work without keeping the PIN on the screen", async () => {
    (mockAuth.signInWithPin as jest.Mock).mockRejectedValue(new Error("The staff number or PIN is not right."));
    await render(<PinSignInScreen onEmail={jest.fn()} />);
    expect(screen.getByLabelText("Staff number or phone number").props.value).toBe("D-1");
    await fireEvent.changeText(screen.getByLabelText("PIN"), "804716");
    await fireEvent.press(screen.getByRole("button", { name: "Sign in" }));
    await waitFor(() => expect(screen.getByText("The staff number or PIN is not right.")).toBeTruthy());
    expect(screen.getByLabelText("PIN").props.value).toBe("");
  });

  it("offers the names of a shared phone and fills in nobody", async () => {
    Object.assign(mockAuth, { phone: { company: "Zeta Fuels", shared: true, staffNo: null }, people: [{ userId: "1", staffNo: "D-1", name: "Sipho D" }, { userId: "2", staffNo: "D-2", name: "Anele M" }] });
    await render(<PinSignInScreen onEmail={jest.fn()} />);
    expect(screen.getByLabelText("Staff number or phone number").props.value).toBe("");
    await fireEvent.press(screen.getByRole("button", { name: "Anele M" }));
    await fireEvent.changeText(screen.getByLabelText("PIN"), "804716");
    await fireEvent.press(screen.getByRole("button", { name: "Sign in" }));
    await waitFor(() => expect(mockAuth.signInWithPin).toHaveBeenCalledWith("D-2", "804716"));
  });

  it("asks for the new PIN twice", async () => {
    await render(<ChoosePinScreen />);
    await fireEvent.changeText(screen.getByLabelText("The PIN you got"), "111222"); await fireEvent.changeText(screen.getByLabelText("New PIN"), "804716"); await fireEvent.changeText(screen.getByLabelText("New PIN again"), "804717");
    await fireEvent.press(screen.getByRole("button", { name: "Save my PIN" }));
    expect(mockAuth.changePin).not.toHaveBeenCalled(); expect(screen.getByText("The two new PINs are not the same.")).toBeTruthy();
    await fireEvent.changeText(screen.getByLabelText("New PIN again"), "804716"); await fireEvent.press(screen.getByRole("button", { name: "Save my PIN" }));
    await waitFor(() => expect(mockAuth.changePin).toHaveBeenCalledWith("111222", "804716"));
  });
});
