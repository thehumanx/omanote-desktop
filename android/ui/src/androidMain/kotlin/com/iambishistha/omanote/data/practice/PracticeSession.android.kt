package com.iambishistha.omanote.data.practice

import android.content.Context
import androidx.room.Room
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.ui.tour.TourRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** The practice session on its own in-memory database (Android's Room needs a Context for one). */
fun PracticeSession(context: Context, clock: Clock, todayKey: StateFlow<String>, parentScope: CoroutineScope, tour: TourRunner): PracticeSession =
    PracticeSession(Room.inMemoryDatabaseBuilder(context.applicationContext, OmanoteDb::class.java).build(), clock, todayKey, parentScope, tour)
