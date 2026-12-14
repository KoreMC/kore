/**
 * @packageDocumentation
 * Kore's forms, shaped after Script API's `@minecraft/server-ui`: a window
 * of buttons, a message with two buttons, or fields to fill in, each shown
 * to a player and giving a promise of what they did.
 *
 * @example
 * ```ts
 * import { ActionFormData } from '@kore-bds/ui';
 *
 * const response = await new ActionFormData().title('Warps').button('Spawn').button('Arena').show(player);
 * if (!response.canceled) player.sendMessage(`Off to ${response.selection === 0 ? 'spawn' : 'the arena'}`);
 * ```
 */

import { Player, RawMessage } from '@kore-bds/core';

/**
 * Why a form has no answer, though the player had it: they closed it, or
 * it couldn't be shown.
 */
export enum FormCancelationReason {
    /**
     * @remarks
     * It couldn't be shown, as they had something else up: another form,
     * or a screen like chat or their inventory. Showing it again a moment
     * later often works.
     */
    UserBusy = 'UserBusy',
    /**
     * @remarks
     * They closed it, or {@link UIManager.closeAllForms} did.
     */
    UserClosed = 'UserClosed',
}

/**
 * Why a form's promise was rejected: there'll be no answer at all.
 */
export enum FormRejectReason {
    /**
     * @remarks
     * The player's answer couldn't be read, as it wasn't one the form could
     * have: a button it doesn't have, or a value no field takes.
     */
    MalformedResponse = 'MalformedResponse',
    /**
     * @remarks
     * They left the server, or the world, before answering. A plugin runs a
     * copy of its own in each world, so the world they went to hears no
     * answer either.
     */
    PlayerQuit = 'PlayerQuit',
    /**
     * @remarks
     * The server stopped before they answered.
     */
    ServerShutdown = 'ServerShutdown',
}

/**
 * What a form's promise is rejected with, when there'll be no answer.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class FormRejectError extends Error {
    private constructor();
    /**
     * @remarks
     * Why there'll be no answer.
     */
    readonly reason: FormRejectReason;
}

/**
 * What became of a form: answered, or canceled.
 */
export class FormResponse {
    private constructor();
    /**
     * @remarks
     * Why it wasn't answered, or undefined if it was.
     */
    readonly cancelationReason?: FormCancelationReason;
    /**
     * @remarks
     * Whether it went unanswered: closed, or not shown as the player was
     * busy.
     */
    readonly canceled: boolean;
}

/**
 * What became of an {@link ActionFormData}.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class ActionFormResponse extends FormResponse {
    private constructor();
    /**
     * @remarks
     * The button they pressed, from 0 for the first, counting only buttons,
     * not headers, labels or dividers. Undefined if it was canceled.
     */
    readonly selection?: number;
}

/**
 * What became of a {@link MessageFormData}.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class MessageFormResponse extends FormResponse {
    private constructor();
    /**
     * @remarks
     * The button they pressed: 0 for `button1`, 1 for `button2`. Undefined
     * if it was canceled.
     */
    readonly selection?: number;
}

/**
 * What became of a {@link ModalFormData}.
 */
// @ts-ignore Class inheritance allowed for native defined classes
export class ModalFormResponse extends FormResponse {
    private constructor();
    /**
     * @remarks
     * A value for each of the form's elements, in the order they were added:
     * a text field's text, a toggle's `true` or `false`, a slider's number,
     * and the index of a dropdown's item, from 0. A header, label or
     * divider's is undefined. Undefined if it was canceled.
     *
     * @example
     * ```ts
     * const [name, pvp] = response.formValues as [string, boolean];
     * ```
     */
    readonly formValues?: (boolean | number | string | undefined)[];
}

/**
 * A window of buttons, as Script API's `ActionFormData`: a title, a body,
 * and buttons, with headers, labels and dividers among them. Each method
 * gives the form back, to chain them.
 *
 * @example
 * ```ts
 * new ActionFormData()
 *     .title('Shop')
 *     .body('What would you like?')
 *     .button('Bread', 'textures/items/bread')
 *     .button('Torches', 'textures/blocks/torch_on')
 *     .show(player)
 *     .then((response) => { if (response.selection === 0) giveBread(player); });
 * ```
 */
export class ActionFormData {
    /**
     * @remarks
     * Makes an empty one.
     */
    constructor();
    /**
     * @remarks
     * The text under the title, over the buttons.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    body(bodyText: RawMessage | string): ActionFormData;
    /**
     * @remarks
     * Adds a button, with an icon from `iconPath` if it's given: a texture's
     * path in a resource pack, like `textures/items/apple`, or, as Kore's
     * own, a picture's address on the web, from `https://`.
     *
     * @throws `TypeError`
     * For text that isn't text or rawtext, or an icon that isn't text.
     */
    button(text: RawMessage | string, iconPath?: string): ActionFormData;
    /**
     * @remarks
     * Adds a line across the form, between what's above and below.
     */
    divider(): ActionFormData;
    /**
     * @remarks
     * Adds a heading, in larger text.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    header(text: RawMessage | string): ActionFormData;
    /**
     * @remarks
     * Adds a line of text.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    label(text: RawMessage | string): ActionFormData;
    /**
     * @remarks
     * Shows it to `player`. The promise resolves once they press a button,
     * close it, or it can't be shown, and is rejected with a
     * {@link FormRejectError} if there'll be no answer, as they left.
     *
     * @throws `TypeError`
     * For anything but a {@link Player}.
     */
    show(player: Player): Promise<ActionFormResponse>;
    /**
     * @remarks
     * The text at the top.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    title(titleText: RawMessage | string): ActionFormData;
}

/**
 * A message with two buttons, as Script API's `MessageFormData`, to ask a
 * question with two answers. `button1` is selection 0, and `button2` is 1.
 *
 * @example
 * ```ts
 * const response = await new MessageFormData().title('Reset?').body('Start over?').button1('Yes').button2('No').show(player);
 * if (response.selection === 0) reset(player);
 * ```
 */
export class MessageFormData {
    /**
     * @remarks
     * Makes an empty one.
     */
    constructor();
    /**
     * @remarks
     * The message, over the buttons.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    body(bodyText: RawMessage | string): MessageFormData;
    /**
     * @remarks
     * The first button's text: selection 0.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    button1(text: RawMessage | string): MessageFormData;
    /**
     * @remarks
     * The second button's text: selection 1.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    button2(text: RawMessage | string): MessageFormData;
    /**
     * @remarks
     * Shows it to `player`. The promise resolves once they press a button,
     * close it, or it can't be shown, and is rejected with a
     * {@link FormRejectError} if there'll be no answer, as they left.
     *
     * @throws `TypeError`
     * For anything but a {@link Player}.
     */
    show(player: Player): Promise<MessageFormResponse>;
    /**
     * @remarks
     * The text at the top.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    title(titleText: RawMessage | string): MessageFormData;
}

/**
 * Fields to fill in, as Script API's `ModalFormData`: text fields,
 * toggles, sliders and dropdowns, with headers, labels and dividers among
 * them. Its response has a value for each, in the order they were added.
 *
 * @example
 * ```ts
 * const response = await new ModalFormData()
 *     .title('Settings')
 *     .textField('Nickname', 'Steve')
 *     .toggle('Show coordinates', { defaultValue: true })
 *     .slider('Render distance', 2, 16, { valueStep: 2, defaultValue: 8 })
 *     .dropdown('Colour', ['Red', 'Green', 'Blue'])
 *     .show(player);
 * if (!response.canceled) {
 *     const [nickname, coordinates, distance, colour] = response.formValues!;
 * }
 * ```
 */
export class ModalFormData {
    /**
     * @remarks
     * Makes an empty one.
     */
    constructor();
    /**
     * @remarks
     * Adds a line across the form, between what's above and below. Its value
     * in the response is undefined.
     */
    divider(): ModalFormData;
    /**
     * @remarks
     * Adds a dropdown of `items`, whose value in the response is the index
     * of the one picked, from 0.
     *
     * @throws `TypeError`
     * For items that aren't a list of text or rawtext.
     * @throws `RangeError`
     * For a default index less than 0.
     */
    dropdown(label: RawMessage | string, items: (RawMessage | string)[], dropdownOptions?: ModalFormDataDropdownOptions): ModalFormData;
    /**
     * @remarks
     * Adds a heading, in larger text. Its value in the response is
     * undefined.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    header(text: RawMessage | string): ModalFormData;
    /**
     * @remarks
     * Adds a line of text. Its value in the response is undefined.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    label(text: RawMessage | string): ModalFormData;
    /**
     * @remarks
     * Shows it to `player`. The promise resolves once they submit it, close
     * it, or it can't be shown, and is rejected with a
     * {@link FormRejectError} if there'll be no answer, as they left.
     *
     * @throws `TypeError`
     * For anything but a {@link Player}.
     */
    show(player: Player): Promise<ModalFormResponse>;
    /**
     * @remarks
     * Adds a slider from `minimumValue` to `maximumValue`, whose value in
     * the response is the number it's at.
     *
     * @throws `TypeError`
     * For a minimum, maximum, step or default that isn't a number.
     * @throws `RangeError`
     * For a maximum less than the minimum, or a step of 0 or less.
     */
    slider(label: RawMessage | string, minimumValue: number, maximumValue: number, sliderOptions?: ModalFormDataSliderOptions): ModalFormData;
    /**
     * @remarks
     * The submit button's text, `Submit` if it isn't set.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    submitButton(submitButtonText: RawMessage | string): ModalFormData;
    /**
     * @remarks
     * Adds a text field, showing `placeholderText` while it's empty, whose
     * value in the response is what they typed.
     *
     * @throws `TypeError`
     * For a label, placeholder or default that isn't text or rawtext.
     */
    textField(label: RawMessage | string, placeholderText: RawMessage | string, textFieldOptions?: ModalFormDataTextFieldOptions): ModalFormData;
    /**
     * @remarks
     * The text at the top.
     *
     * @throws `TypeError`
     * For anything but text or rawtext.
     */
    title(titleText: RawMessage | string): ModalFormData;
    /**
     * @remarks
     * Adds a toggle, whose value in the response is `true` if it's on.
     *
     * @throws `TypeError`
     * For a default that isn't `true` or `false`.
     */
    toggle(label: RawMessage | string, toggleOptions?: ModalFormDataToggleOptions): ModalFormData;
}

/**
 * How a {@link ModalFormData}'s dropdown starts.
 */
export interface ModalFormDataDropdownOptions {
    /**
     * @remarks
     * The item picked to start with, from 0: the first, if it isn't given.
     * One past the last picks the last.
     */
    defaultValueIndex?: number;
    /**
     * @remarks
     * Text shown on hovering over it.
     */
    tooltip?: RawMessage | string;
}

/**
 * How a {@link ModalFormData}'s slider moves and starts.
 */
export interface ModalFormDataSliderOptions {
    /**
     * @remarks
     * Where it starts: the minimum, if it isn't given. One outside the
     * slider is moved onto it.
     */
    defaultValue?: number;
    /**
     * @remarks
     * Text shown on hovering over it.
     */
    tooltip?: RawMessage | string;
    /**
     * @remarks
     * How far each notch moves it: 1, if it isn't given.
     */
    valueStep?: number;
}

/**
 * How a {@link ModalFormData}'s text field starts.
 */
export interface ModalFormDataTextFieldOptions {
    /**
     * @remarks
     * The text in it to start with: none, if it isn't given.
     */
    defaultValue?: RawMessage | string;
    /**
     * @remarks
     * Text shown on hovering over it.
     */
    tooltip?: RawMessage | string;
}

/**
 * How a {@link ModalFormData}'s toggle starts.
 */
export interface ModalFormDataToggleOptions {
    /**
     * @remarks
     * Whether it starts on: off, if it isn't given.
     */
    defaultValue?: boolean;
    /**
     * @remarks
     * Text shown on hovering over it.
     */
    tooltip?: RawMessage | string;
}

/**
 * What closes players' forms, as Script API's `UIManager`: {@link uiManager}.
 */
export class UIManager {
    private constructor();
    /**
     * @remarks
     * Closes every form `player` has up. Each one's promise resolves as
     * canceled, {@link FormCancelationReason.UserClosed}.
     *
     * @throws `TypeError`
     * For anything but a {@link Player}.
     */
    closeAllForms(player: Player): void;
}

/**
 * Closes players' forms.
 */
export const uiManager: UIManager;
