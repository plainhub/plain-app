package com.ismartcoding.plain.platform.network.ble

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

class BleStreamTest {
    @Test
    fun keepsFollowUpAndOtherChannelMessagesFromTheSameRead() {
        val inbox = BleInbox()
        val ack = byteArrayOf(1)
        val accepted = byteArrayOf(2, 3)
        val http = byteArrayOf(4)
        inbox.add(listOf(BleUuids.NEARBY to ack, BleUuids.NEARBY to accepted, BleUuids.HTTP to http))
        assertContentEquals(ack, inbox.take(BleUuids.NEARBY))
        assertContentEquals(accepted, inbox.take(BleUuids.NEARBY))
        assertNull(inbox.take(BleUuids.NEARBY))
        assertContentEquals(http, inbox.take(BleUuids.HTTP))
    }
}
