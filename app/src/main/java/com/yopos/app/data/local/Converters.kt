package com.yopos.app.data.local

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.yopos.app.domain.model.CartItem
import com.yopos.app.domain.model.MenuModifier
import com.yopos.app.domain.model.MenuVariant
import com.yopos.app.domain.model.OutletAssignment
import com.yopos.app.domain.model.PaymentEntry

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromStringList(value: List<String>?): String = gson.toJson(value ?: emptyList<String>())

    @TypeConverter
    fun toStringList(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<String>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }

    @TypeConverter
    fun fromOutletAssignmentList(value: List<OutletAssignment>?): String =
        gson.toJson(value ?: emptyList<OutletAssignment>())

    @TypeConverter
    fun toOutletAssignmentList(value: String?): List<OutletAssignment> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<OutletAssignment>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }

    @TypeConverter
    fun fromVariantList(value: List<MenuVariant>?): String =
        gson.toJson(value ?: emptyList<MenuVariant>())

    @TypeConverter
    fun toVariantList(value: String?): List<MenuVariant> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<MenuVariant>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }

    @TypeConverter
    fun fromModifierList(value: List<MenuModifier>?): String =
        gson.toJson(value ?: emptyList<MenuModifier>())

    @TypeConverter
    fun toModifierList(value: String?): List<MenuModifier> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<MenuModifier>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }

    @TypeConverter
    fun fromCartItemList(value: List<CartItem>?): String =
        gson.toJson(value ?: emptyList<CartItem>())

    @TypeConverter
    fun toCartItemList(value: String?): List<CartItem> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<CartItem>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }

    @TypeConverter
    fun fromPaymentList(value: List<PaymentEntry>?): String =
        gson.toJson(value ?: emptyList<PaymentEntry>())

    @TypeConverter
    fun toPaymentList(value: String?): List<PaymentEntry> {
        if (value.isNullOrBlank()) return emptyList()
        val type = object : TypeToken<List<PaymentEntry>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }
}
