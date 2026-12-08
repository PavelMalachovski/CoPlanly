package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.ParentNames

/**
 * The slot whose colour [event] is drawn in.
 *
 * A shared event wears the colour of its `parentOwner`, the parent whose day it falls on. A private
 * event is its author's alone (it never leaves their phone), so it wears the author's own colour:
 * the custody wash already says whose day it is (tester feedback, 8 December 2026). `parentOwner`
 * itself is not changed, because it stays a custody fact the event keeps if it is ever shared.
 *
 * The author is found by `createdByFirebaseUid`, else the reader, since a private event is only
 * ever on its author's phone; with neither known the owner's slot is kept.
 */
internal fun eventColourSlot(event: Event, parentNames: ParentNames): String =
    if (event.isPrivate) {
        parentNames.slotForUid(event.createdByFirebaseUid)
            ?: parentNames.parents.me?.slot
            ?: event.parentOwner
    } else {
        event.parentOwner
    }

/** This event with its `parentOwner` set to [eventColourSlot], for a view that only draws it. */
internal fun Event.inAuthorColour(parentNames: ParentNames): Event =
    if (isPrivate) copy(parentOwner = eventColourSlot(this, parentNames)) else this
