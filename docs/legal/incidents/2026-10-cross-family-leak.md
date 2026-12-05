# Incident 2026-10: one family's records readable by another family's parent (R20, R21)

> **Status: open.** Opened 5 December 2026, when the owner reversed the decision of 20 October
> 2026 not to repair (DPIA R20). This file is the breach assessment `BREACH-PROCEDURE.md` §3
> asks for, the runbook to close it, and the drafts of the two notices. It names no person, no
> uid and no family: the facts the operator collects go in the private register
> (`BREACH-PROCEDURE.md` §6), never here, because this repository is public.
>
> Not legal advice. Counsel reviews the assessment (§3) and both drafts (§5, §6) before anything
> is sent.

## 1. What happened

A parent who co-parents in two families (Alice with Bob, and Alice with Carol) switched the family
on screen. Until the October 2026 fix, every writer of a child's or a pet's audience named the
co-parent of the family **on screen**, not of the record's own family. So one sync after the switch
re-uploaded the first family's children with `sharedWith: [Alice, Carol]`, and a pet pull added
Carol beside Bob. `firestore.rules` accepted it, because it bounded an audience by the writer's
co-parents rather than by the record's family (CLAUDE.md item 38, DPIA R20).

The same switch let the phone write the first family's custody schedule into the second family's
document (DPIA R21, CLAUDE.md item 41).

| | R20: child and pet records | R21: custody schedule |
| --- | --- | --- |
| Data | Child: name, date of birth, school, activities, contacts, **medical profile** (allergies, medications, conditions, blood group, vaccinations, notes) and medical photo references; pet: name, details, photo references | The pattern of days, seasonal layers with the names the parents gave them, which child follows a schedule of its own (by record id) |
| Special category | **Yes**: a child's health data (Art. 9) | No |
| Readable by | The other family's parent, through the app's normal sync | The other family's co-parent |
| Integrity | The first family's co-parent **lost** access to their own child's record until a save restored it | The second family's schedule was **overwritten** |
| Still exposed | **Yes**: records written before the fix keep the outsider in `sharedWith`, because the repair was not run | Until each affected family sets its schedule again |

Medical photos were **not** exposed by this path: since L-4 a photo is readable only by the two
uids its family id names (`storage.rules`), and a leaked `sharedWith` does not change the path.

## 2. Timeline

| Date | Event |
| --- | --- |
| October 2026 | Found in the closed test, reported by a tester who co-parents in two families. **This is the date of awareness: the 72 hours of Art. 33(1) started then.** |
| October 2026 | Fixed in the client and in `firestore.rules`; `repairChildAndPetAudiences` written and tested |
| 20 October 2026 | Owner decision: the repair is not run, the residual risk accepted (DPIA R20) |
| Before 5 December 2026 | `firestore.rules` with the family bound deployed (owner, 5 December 2026), so no client can write the leak again |
| 5 December 2026 | Decision reversed: assess, notify, repair. `repairChildAndPetAudiences` gains `report: true`, which returns (and never logs) the affected families |

## 3. Assessment (`BREACH-PROCEDURE.md` §3)

**Is it a personal data breach?** Yes, if the records held real people's data. Art. 4(12) covers
"unauthorised disclosure of, or access to" personal data, accidental included. Loss of the first
co-parent's access is a breach of availability too. **The one way it is not**: every affected
record was invented test data. Ask the affected testers (§4, step 3) before relying on that, and
record the answer.

**Risk to the people concerned.** `BREACH-PROCEDURE.md` §3 says: "Health data about children is
high risk by default." It applies here.

- The recipient is a specific, known person: the other co-parent of the same parent. That person
  is often an ex-partner, or a new partner of the first family's ex. In a separation this is the
  scenario DPIA R1 and R5 are about.
- The data subjects are children.
- **Mitigating factors**, to be stated, not relied on:
  - the recipient is a single identified user bound by the terms;
  - the app shows another family's child only under that family;
  - the scale is a closed test;
  - no photo was exposed.
- **Aggravating factors**: the exposure was known and left in place for about six weeks.

**Conclusion, subject to counsel:**

- **R20 is high risk.** Notify the ÚOOÚ (Art. 33) and tell the affected families (Art. 34).
  The exception is records the testers confirm were invented.
- **R21** (a schedule, no special category) is a risk, not a high risk. Notify it in the same
  report, and tell the families concerned so they can check their schedule.
- **The notification is late.** Art. 33(1) requires the delay to be explained (§5). Notifying late,
  with reasons, is far better than not notifying.

## 4. Runbook (the operator)

Each step goes in the register (`BREACH-PROCEDURE.md` §6) with its date.

1. **Deploy the functions** with the report option (`firebase deploy --only functions`). The rules
   with the family bound are already live; nothing else changes.
2. **Measure, write nothing.** Call `repairChildAndPetAudiences` as an operator (on
   `BACKFILL_ADMIN_UIDS`) with `{"dryRun": true, "report": true}`.
   - It returns the counts and `affectedFamilies`: per family, `{familyId, childRecords,
     petRecords, outsiders}`.
   - Save the result **in the private register only**: not in this repository, a ticket, a chat
     or a log. The function's own log carries the counts alone.
3. **Real or test data?** For each affected family, the parents are the two uids of `familyId`.
   Ask whether the children's records were real.
   - Record the answer.
   - A family whose records were invented drops out of §5's counts and §6's messages.
4. **Notify the ÚOOÚ** with §5's text, filled in from steps 2 and 3, through the online form
   ("Ohlášení porušení zabezpečení osobních údajů"). Record the date and the reference number.
5. **Repair.** Call `repairChildAndPetAudiences` with `{}` (no dry run).
   - A dry run afterwards must report `repaired: 0`.
   - Record both results.
6. **Tell the families** (§6) without undue delay after the repair. Send it to both parents of
   each affected family (the first family's), by e-mail to the account address, in the language
   the account uses.
7. **R21.** For each parent in two families who used the custody schedule:
   - ask both families to check their schedule and set it again if it is wrong (§6, second
     paragraph);
   - the closed test's two-family accounts must run a build with schema 45 or later.
8. **Close.** Within two weeks (`BREACH-PROCEDURE.md` §8):
   - DPIA R20 and R21 → residual Low;
   - this file's status → closed, with the date;
   - send ÚOOÚ any follow-up it asked for (Art. 33(4)).

## 5. Draft: notification to the ÚOOÚ (Art. 33(3)), in Czech

> Fill each `[…]` from the register. Counsel reviews before sending.

**Povaha porušení.** Chyba v mobilní aplikaci CoPlanly (sdílený kalendář pro rozvedené rodiče).
Rodič, který vychovává děti ve dvou rodinách, po přepnutí zobrazené rodiny synchronizoval záznamy
dětí a domácích zvířat první rodiny se sdílením rodiči druhé rodiny. Bezpečnostní pravidla databáze
tomu tehdy nezabránila. Šlo o nezamýšlené zpřístupnění (důvěrnost). Rodič první rodiny navíc dočasně
ztratil přístup k záznamu svého dítěte (dostupnost). Totéž přepnutí mohlo přepsat rozpis péče
druhé rodiny rozpisem první rodiny (integrita).

**Kategorie a počet subjektů a záznamů.**
- Děti: [N] záznamů ve [F] rodinách. Jméno, datum narození, škola, kroužky, kontakty a
  **zdravotní údaje**: alergie, léky, diagnózy, krevní skupina, očkování, poznámky (čl. 9 GDPR).
- Domácí zvířata: [P] záznamů.
- Rozpis péče: [S] rodin.
- Fotografie lékařských zpráv zpřístupněny nebyly: přístup k nim je omezen na rodiče dané rodiny.

**Příjemce.** V každém případě jeden konkrétní registrovaný uživatel aplikace: druhý rodič téhož
rodiče v jiné rodině. Celkem [O] uživatelů.

**Kdy.** Chyba existovala od [datum vydání funkce více rodin]. Zjištěna v [datum v říjnu 2026]
během uzavřeného testování.

**Pravděpodobné důsledky.** Druhý rodič mohl v aplikaci vidět zdravotní a osobní údaje dítěte
z jiné rodiny. V situaci rozchodu rodičů to může vést k napětí nebo zneužití informací. Nic
nenasvědčuje tomu, že by údaje opustily aplikaci, ale vyloučit to nelze.

**Přijatá opatření.**
- V říjnu 2026 opravena aplikace i bezpečnostní pravidla databáze, takže zápis už nelze zopakovat.
  Opravu ověřují automatické testy mezi třemi účty.
- [datum]: odebrali jsme přístup všem neoprávněným uživatelům ze všech dotčených záznamů.
- [datum]: informovali jsme dotčené rodiče a vyzvali je ke kontrole rozpisu péče.

**Zpoždění ohlášení (čl. 33 odst. 1).** Porušení jsme zjistili v říjnu 2026. Tehdy jsme chybně
vyhodnotili, že po opravě aplikace a pravidel není ohlášení třeba, a zbývající záznamy jsme
neopravili. 5. prosince 2026 jsme rozhodnutí přehodnotili, záznamy opravili a porušení ohlašujeme.
Postup jsme upravili tak, aby se podobné vyhodnocení neopakovalo bez písemného stanoviska právníka.

**Kontakt.** [jméno, e-mail pro ochranu osobních údajů, telefon]

## 6. Draft: message to an affected family (Art. 34)

> Send in the account's language. English and Czech are here; translate for de, ru and uk before
> sending, keeping every fact. Plain language, no blame, nothing that names the recipient
> beyond what the family already knows (they know who the other family's parent is).

**English.**

> Subject: An error in CoPlanly made your child's record visible to another parent
>
> Between [date] and [date], an error in CoPlanly let [the other co-parent's first name], who
> shares another family with [the parent's first name], see your child's record in the app: name,
> date of birth, school, contacts and medical details (allergies, medications, conditions, blood
> group, vaccinations, notes). Photos of medical documents were not visible.
>
> We fixed the error in October 2026, so it cannot happen again. On [date] we removed that access
> from every record it reached. We should have told you in October, and we are sorry we did not.
>
> What you can do: open your child's record and check that it is complete and correct. If you use
> the custody schedule, check that it is the schedule you agreed, and set it again if not. If you
> have questions, or want to complain, write to [privacy contact]. You may also complain to the
> Czech data protection authority, ÚOOÚ (uoou.gov.cz), or to the authority where you live.

**Česky.**

> Předmět: Chyba v CoPlanly zpřístupnila záznam vašeho dítěte jinému rodiči
>
> Od [datum] do [datum] chyba v CoPlanly umožnila, aby [křestní jméno druhého rodiče], který
> s [křestní jméno rodiče] vychovává děti v jiné rodině, viděl v aplikaci záznam vašeho dítěte:
> jméno, datum narození, školu, kontakty a zdravotní údaje (alergie, léky, diagnózy, krevní
> skupinu, očkování, poznámky). Fotografie lékařských zpráv viditelné nebyly.
>
> Chybu jsme opravili v říjnu 2026 a nemůže se opakovat. [datum] jsme tento přístup odebrali ze
> všech dotčených záznamů. Měli jsme vás informovat už v říjnu a omlouváme se, že jsme to neudělali.
>
> Co můžete udělat: otevřete záznam dítěte a zkontrolujte, že je úplný a správný. Pokud používáte
> rozpis péče, zkontrolujte, že odpovídá dohodě, a případně ho nastavte znovu. S dotazy nebo
> stížností se obraťte na [kontakt]. Stížnost můžete podat také u ÚOOÚ (uoou.gov.cz).

## 7. What changes so this does not repeat

- `BREACH-PROCEDURE.md` §3: a decision **not** to notify a breach that touches a child's health
  data needs counsel's written conclusion, recorded in the register. "Fixed in code" is not a
  reason not to notify.
- `repairChildAndPetAudiences`'s `report` option keeps the scope of a leak measurable without
  writing a uid into a log.
