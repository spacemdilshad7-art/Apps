package com.example.data.db

object DefaultCategories {
    val all: List<CategoryEntity> = listOf(
        // 14 Default Expense Categories
        CategoryEntity("cat_food", "Food & Restaurant", "भोजन और रेस्तरां", "EXPENSE", "restaurant", 0xFFE65100, true, 1),
        CategoryEntity("cat_fuel", "Petrol & Diesel", "पेट्रोल और डीजल", "EXPENSE", "local_gas_station", 0xFF455A64, true, 2),
        CategoryEntity("cat_shopping", "Shopping", "खरीदारी", "EXPENSE", "shopping_bag", 0xFF8E24AA, true, 3),
        CategoryEntity("cat_medical", "Medical & Healthcare", "चिकित्सा और स्वास्थ्य", "EXPENSE", "medical_services", 0xFFD32F2F, true, 4),
        CategoryEntity("cat_electricity", "Electricity Bill", "बिजली का बिल", "EXPENSE", "bolt", 0xFFF9A825, true, 5),
        CategoryEntity("cat_mobile", "Mobile Recharge", "मोबाइल रिचार्ज", "EXPENSE", "smartphone", 0xFF00838F, true, 6),
        CategoryEntity("cat_internet", "Internet Bill", "इंटरनेट बिल", "EXPENSE", "wifi", 0xFF1565C0, true, 7),
        CategoryEntity("cat_travel", "Travel & Transport", "यात्रा और परिवहन", "EXPENSE", "directions_bus", 0xFF2E7D32, true, 8),
        CategoryEntity("cat_household", "Household Expenses", "घरेलू खर्च", "EXPENSE", "home", 0xFF5D4037, true, 9),
        CategoryEntity("cat_rent", "Rent", "किराया", "EXPENSE", "apartment", 0xFF3949AB, true, 10),
        CategoryEntity("cat_emi", "EMI & Loan Payments", "ईएमआई और लोन भुगतान", "EXPENSE", "account_balance", 0xFFC62828, true, 11),
        CategoryEntity("cat_education", "Education", "शिक्षा", "EXPENSE", "school", 0xFF0277BD, true, 12),
        CategoryEntity("cat_personal", "Personal Expenses", "व्यक्तिगत खर्च", "EXPENSE", "person", 0xFF6A1B9A, true, 13),
        CategoryEntity("cat_other_expense", "Other Expenses", "अन्य खर्च", "EXPENSE", "more_horiz", 0xFF546E7A, true, 14),

        // 5 Default Income Categories
        CategoryEntity("inc_salary", "Monthly Salary", "मासिक वेतन", "INCOME", "work", 0xFF0D7A52, true, 1),
        CategoryEntity("inc_incentive", "Incentives", "प्रोत्साहन राशि", "INCOME", "trending_up", 0xFF2E7D32, true, 2),
        CategoryEntity("inc_business", "Business Income", "व्यापार आय", "INCOME", "store", 0xFF00695C, true, 3),
        CategoryEntity("inc_freelance", "Freelance Income", "फ्रीलांस आय", "INCOME", "laptop", 0xFF0277BD, true, 4),
        CategoryEntity("inc_other", "Other Income", "अन्य आय", "INCOME", "savings", 0xFF558B2F, true, 5)
    )
}
