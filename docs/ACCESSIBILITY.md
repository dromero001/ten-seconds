# Accessibility

[En español](es/ACCESSIBILITY.md)

The aim is WCAG 2.2, level AA. **It is an aim, not a certificate**: nobody has audited it.

## What has been done

- Everything can be used with the keyboard alone, and the focus goes to what has changed: a new page, the result of a check, a
  warning.
- Each step says where it is with a heading. The end of a payment is announced without having to look for it.
- Mistakes are explained in words, mark the field they come from, and nothing that was written is lost.
- No state is told by colour alone. Light and dark follow the system.
- It works at 320 pixels wide, which is also how it looks with the letters four times bigger on an ordinary screen. Only the table
  for the bank's own people scrolls sideways.
- Before signing out for safety there is a minute's warning and one button to stay.
- Plain words. "We do not know yet whether it arrived", not "status UNCONFIRMED".

## What the tests check

On every change, in a real browser: a whole payment only with the keyboard; every page and the difficult moments of a payment against
the automatic rules of axe, in light and dark; every page in the four languages; and that nothing sticks out at 320 pixels.

They have been useful. They found that the notice at the top was outside every region of the page, that the result of a payment had
stopped being a heading, and that whoever typed faster than the bank answered was told that a good IBAN was wrong.

## What is missing

- **Nobody who uses a screen reader every day has tried it.** Automatic rules find only part of the problems.
- A pass by hand with NVDA and VoiceOver, and with voice control.
- Basque and French have been checked against dictionaries, official term banks and real banks' pages, but not yet by a speaker. A bad translation is a barrier too, so the app says so.
