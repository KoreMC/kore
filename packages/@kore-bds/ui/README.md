# @kore-bds/ui

Typings for Kore's forms, shaped after Script API's `@minecraft/server-ui`: a window of buttons, a message with two buttons, or fields to fill in. Each is shown to a player and gives a promise of what they did.

```sh
npm install --save-dev @kore-bds/ui
```

## Buttons

```ts
import { ActionFormData } from '@kore-bds/ui';

const response = await new ActionFormData()
	.title('Warps')
	.body('Where to?')
	.button('Spawn', 'textures/items/compass_item')
	.divider()
	.button('Arena', 'textures/items/diamond_sword')
	.show(player);
if (response.selection === 1) sendToArena(player);
```

`selection` is the button pressed, from 0, counting only buttons: `header`, `label` and `divider` add text and lines between them. A button's icon is a texture's path, or, as Kore's own, a picture's address from `https://`. The client only fetches a picture from the web once something about the player changes with the form up, so Kore sends their experience again, as it is, a moment after showing it.

## A yes or no

```ts
import { MessageFormData } from '@kore-bds/ui';

const response = await new MessageFormData().title('Reset?').body('Start over from nothing?').button1('Yes').button2('No').show(player);
if (response.selection === 0) reset(player);
```

`button1` is selection 0, and `button2` is 1.

## Fields to fill in

```ts
import { ModalFormData } from '@kore-bds/ui';

const response = await new ModalFormData()
	.title('Settings')
	.textField('Nickname', 'Steve', { defaultValue: player.name })
	.toggle('PvP', { defaultValue: true })
	.slider('Volume', 0, 10, { valueStep: 1, defaultValue: 5 })
	.dropdown('Team', ['Red', 'Blue'])
	.submitButton('Save')
	.show(player);
if (!response.canceled) {
	const [nickname, pvp, volume, team] = response.formValues!;
}
```

`formValues` has a value for each element, in order: a text field's text, a toggle's `true` or `false`, a slider's number, a dropdown's index. A `header`, `label` or `divider`'s is `undefined`.

## When there's no answer

A response is `canceled` when the player closed the form, `FormCancelationReason.UserClosed`, or it couldn't be shown, `UserBusy`, as they had something else up, like chat or their inventory. A form shown from a command often finds chat still up, so it's worth trying again a moment later:

```ts
import { system } from '@kore-bds/core';
import { FormCancelationReason } from '@kore-bds/ui';

async function showWhenFree(form: ActionFormData, player: Player) {
	for (let tries = 0; tries < 10; tries++) {
		const response = await form.show(player);
		if (response.cancelationReason !== FormCancelationReason.UserBusy) return response;
		await system.waitTicks(10);
	}
}
```

The promise is rejected with a `FormRejectError` when there'll be no answer at all: its `reason` is `PlayerQuit` if they left the server or the world, `ServerShutdown` if the server stopped, and `MalformedResponse` for an answer the form couldn't have had.

`uiManager.closeAllForms(player)` closes every form they have up, each answered as `UserClosed`.

Text can be rawtext anywhere it can be text, like `{ translate: 'gui.done' }`, for the player's own language.
