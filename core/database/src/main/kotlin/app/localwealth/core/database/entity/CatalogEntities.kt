package app.localwealth.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.localwealth.core.model.CategoryType

@Entity(
    tableName = "categories",
    foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["parent_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("parent_id")],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "parent_id") val parentId: Long?,
    val name: String,
    val icon: String,
    val type: CategoryType,
    @ColumnInfo(name = "is_system") val isSystem: Boolean,
)

@Entity(
    tableName = "merchants",
    foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["default_category_id"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index(value = ["name"], unique = true), Index("default_category_id")],
)
data class MerchantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "default_category_id") val defaultCategoryId: Long?,
)

/** Raw spellings of a merchant ("ZOMATO*ORDER", "zomato@hdfcbank"), lower-cased. */
@Entity(
    tableName = "merchant_aliases",
    foreignKeys = [ForeignKey(MerchantEntity::class, ["id"], ["merchant_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["alias"], unique = true), Index("merchant_id")],
)
data class MerchantAliasEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "merchant_id") val merchantId: Long,
    val alias: String,
)

@Entity(tableName = "rules", indices = [Index("priority")])
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "matcher_json") val matcherJson: String,
    @ColumnInfo(name = "action_json") val actionJson: String,
    val priority: Int,
    @ColumnInfo(name = "created_from_correction") val createdFromCorrection: Boolean,
    val enabled: Boolean,
)
