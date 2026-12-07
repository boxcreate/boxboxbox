# BOX BOX BOX design language

This document defines the visual language of the app. Every screen follows it. It was established
on the Home screen and applies to all other screens. Where a rule here conflicts with an older
screen, the rule wins.

## 1. Principle

Formula 1 is told through its people and its machines. Screens are built from a small number of
large, confident cards led by photographs, with prominent text and efficient use of space.

## 2. Surfaces

1. All content sits inside cards. Text is not placed directly on the black ground, except section
   headers and the text over a full-bleed hero photograph.
2. A card is an extension of its photograph. The rounded photograph forms the top (or one side)
   of the card, and the same card continues as a solid surface that holds the text. The photograph
   and the card body form one shape with one outline and no gap between them.
3. Cards are never nested inside other cards.
4. One outer corner radius is used for all cards. Joins between a photograph and its card body are
   seamless.
5. A screen may open with one full-bleed hero photograph (edge to edge, no outer corners), with its
   headline set over the lower part on a dark fade.

## 3. Imagery

1. **Driver.** The official portrait stands on the team colour with the driver's race number
   artwork behind it. The artwork is sized by the height of the image so that it remains visible
   around the head at every size. No team logo is placed behind a driver.
2. **Team.** The car render stands on the team colour. The whole car is visible and the nose is
   never cropped. A small, crisp white team logo may sit in a clear corner. Nothing is placed behind
   the car.
3. **Race without photographs.** The race image shows the host country's flag with the circuit
   outline drawn in white with a dark under-stroke. When no outline is available, the flag is shown
   alone.
4. Faces are never cropped at the eyes or chin. Images are never stretched.
5. Overlapping backdrops (a number and a logo together, or a logo behind a photograph) are not used.

## 4. Space and layout

1. Every card uses its full width. No card has one side filled and the other side empty.
2. Photographs and text share a card in balance. Figures align to the right edge.
3. Screen gutters are 16 dp. Gaps between equivalent elements are identical across the app.
4. Equivalent components look identical in every screen and in every state.

## 5. Typography

1. Names, race titles, headlines and large figures use the wide display styles (Archivo at width 125,
   extra bold).
2. Clocks and countdowns use the Michroma clock styles. No other text uses them.
3. All other text (card headlines, body copy, labels, buttons, chips) uses Saira at normal width.
4. Timing figures in dense tables use Archivo semi-condensed with tabular numerals.
5. Within a card type there is one title size and one figure size.
6. Labels are written in sentence case. Driver codes (VER, NOR) remain in capitals.
7. Driver and team names come from the app's own driver and team data, so a name reads the same
   everywhere.

## 6. Colour

1. Team colours identify teams and drivers. They are adjusted where needed so that white text on
   them remains readable.
2. Pink is reserved for actions, selection and the brand.
3. Red is reserved for live status.
4. Timing colours (purple fastest, green improvement, yellow caution) are used only with their
   meaning.
5. Gradients, glows and other decorative effects are not used.

## 7. Hierarchy and patterns

1. Each screen has one clear hero. Nothing competes with it.
2. A ranking of three (podium, session result, championship leaders) is shown as a top-three card:
   three driver or team photographs joined to a card body with positions, names and figures.
3. Longer rankings are shown as rows inside a standings card that extends from the leader's
   photograph.
4. Peer items of the same kind (sessions of a weekend) are shown as a horizontal swipe of cards of
   identical size, with the next card visible at the edge.
5. News, videos and reels on Home are shown as a bento grid of photo-led tiles.
6. The app header stays fixed; content fades out beneath it rather than being cut off.

## 8. States

1. Every block has a loading placeholder that matches the size of its loaded content.
2. A block that fails shows a quiet card with a retry action.
3. A block with nothing to show is hidden.

## 9. Interaction

1. Tappable cards open the most obvious destination (a race opens its round, a standings card opens
   the matching standings tab).
2. Touch targets are at least 48 dp.

## 10. Process

Designs are built in the app and checked on a device in every state before they are shown. The
design lab on Home (long press on the wordmark) replays recorded moments of a race weekend for this
purpose.

## 11. Shared components

Every pattern above has one implementation in `ui/design/paddock/`. Screens use these and never
re-create a look-alike; a new reusable piece is added there.

| Pattern | Component |
| --- | --- |
| Section header (and the first header under pinned tabs) | `CardSectionHeader(first)`, `cardSection` |
| A card that continues as rows down a list | `cardTop` / `CardTopFrame` + `cardRows(continues, separator)`, `RowsCard` |
| A driver or team in a ranking | `RankingRow` (`RowPhoto.Driver`, `RowPhoto.Team`; `RowSize.Compact`, `Regular`, `Tall`), `RowFigure` |
| Ranking of three | `TopThreeCard`, `TeamTopThree`, `TopThreeTitleRow` |
| Leader beside a short ranking | `StandingsCard` |
| Switch between views of a page | `CardSwitch` (by index or bound to a pager) |
| Team radio | `TeamRadioCard` |
| Play or pause a clip or episode | `PlayButton` |
| News, videos, reels, posts, episodes | `NewsBento` / `NewsTileCard`, `StoryCard`, `WideTileCard` |
| Notice or failure | `NoticeCard(title?, message, action?)` |
| A driver's name and imagery | `canonical()` (the app's driver, only when it is the same person), `inSeason()` (no number art before 2014) |
