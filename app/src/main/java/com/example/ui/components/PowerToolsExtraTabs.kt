package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.ExpenseEntry
import com.example.data.PersonalProductivityPrefs
import com.example.util.LifestyleCalculators
import com.example.util.SocialBridge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun HealthAndTaxTab(onFeedback: (String) -> Unit) {
    val context = LocalContext.current

    // #18 BMI & Hydration Calculator
    var weightStr by remember { mutableStateOf("68") }
    var heightStr by remember { mutableStateOf("170") }
    val bmi = LifestyleCalculators.calculateBmi(
        weightStr.toDoubleOrNull() ?: 0.0,
        heightStr.toDoubleOrNull() ?: 0.0
    )

    Text("18. BMI & Daily Hydration Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = weightStr,
            onValueChange = { weightStr = it },
            label = { Text("Weight (kg)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = heightStr,
            onValueChange = { heightStr = it },
            label = { Text("Height (cm)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f)
        )
    }
    if (bmi != null) {
        val statusColor = when {
            bmi.bmi < 18.5 -> Color(0xFFF59E0B)
            bmi.bmi < 25.0 -> Color(0xFF10B981)
            bmi.bmi < 30.0 -> Color(0xFFF97316)
            else -> MaterialTheme.colorScheme.error
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = statusColor.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "BMI: ${"%.1f".format(bmi.bmi)} • ${bmi.category}",
                    fontWeight = FontWeight.ExtraBold,
                    color = statusColor
                )
                Text(
                    "Recommended water: ${"%.1f".format(bmi.dailyWaterLiters)} L/day",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    HorizontalDivider()

    // #19 GST / VAT Calculator
    var gstAmountStr by remember { mutableStateOf("1000") }
    var gstRate by remember { mutableStateOf(18.0) }
    var gstInclusive by remember { mutableStateOf(false) }
    val gstRes = LifestyleCalculators.calculateGst(
        gstAmountStr.toDoubleOrNull() ?: 0.0,
        gstRate,
        gstInclusive
    )

    Text("19. GST / VAT Tax Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = gstAmountStr,
        onValueChange = { gstAmountStr = it },
        label = { Text(if (gstInclusive) "MRP / Inclusive Amount (₹)" else "Base Amount (₹)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(5.0, 12.0, 18.0, 28.0).forEach { r ->
            FilterChip(
                selected = gstRate == r,
                onClick = { gstRate = r },
                label = { Text("${r.toInt()}%") }
            )
        }
        FilterChip(
            selected = gstInclusive,
            onClick = { gstInclusive = !gstInclusive },
            label = { Text(if (gstInclusive) "Inclusive" else "Exclusive") }
        )
    }
    if (gstRes != null) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text("Total: ₹${"%.2f".format(gstRes.totalAmount)}", fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                Text(
                    "Base: ₹${"%.2f".format(gstRes.baseAmount)}  •  GST (${gstRate.toInt()}%): ₹${"%.2f".format(gstRes.gstAmount)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    HorizontalDivider()

    // #20 Bill Split & Tip Calculator
    var billStr by remember { mutableStateOf("2400") }
    var tipStr by remember { mutableStateOf("10") }
    var peopleStr by remember { mutableStateOf("4") }
    val splitRes = LifestyleCalculators.calculateSplitTip(
        billStr.toDoubleOrNull() ?: 0.0,
        tipStr.toDoubleOrNull() ?: 0.0,
        peopleStr.toIntOrNull() ?: 0
    )

    Text("20. Quick Bill Split & Tip", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = billStr,
            onValueChange = { billStr = it },
            label = { Text("Bill (₹)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1.2f)
        )
        OutlinedTextField(
            value = tipStr,
            onValueChange = { tipStr = it },
            label = { Text("Tip %") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(0.9f)
        )
        OutlinedTextField(
            value = peopleStr,
            onValueChange = { peopleStr = it.filter(Char::isDigit).take(3) },
            label = { Text("People") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(0.9f)
        )
    }
    if (splitRes != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "₹${"%.2f".format(splitRes.perPerson)} / person",
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Tip: ₹${"%.0f".format(splitRes.tipAmount)} • Total: ₹${"%.0f".format(splitRes.grandTotal)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            FilledTonalButton(
                onClick = {
                    val shareText = "Bill Split (${peopleStr} people)\nTotal: ₹${"%.2f".format(splitRes.grandTotal)} (Tip: ₹${"%.2f".format(splitRes.tipAmount)})\nEach pays: ₹${"%.2f".format(splitRes.perPerson)}"
                    SocialBridge.shareTextEverywhere(context, shareText, "Share Split Bill")
                    onFeedback("Sharing split bill summary")
                },
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share")
            }
        }
    }
}

@Composable
fun ExpenseLedgerTab(onFeedback: (String) -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(PersonalProductivityPrefs.loadExpenses(context)) }
    var labelInput by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var isIncome by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("Food") }
    val categories = listOf("Food", "Travel", "Bills", "Shopping", "Salary", "General")

    val totalIncome = remember(entries) { entries.filter { it.isIncome }.sumOf { it.amount } }
    val totalExpense = remember(entries) { entries.filterNot { it.isIncome }.sumOf { it.amount } }
    val balance = totalIncome - totalExpense
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    Text("21. Personal Expense & Income Ledger", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Net Balance", style = MaterialTheme.typography.labelSmall)
                Text(
                    "₹${"%.2f".format(balance)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (balance >= 0) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("+₹${"%.0f".format(totalIncome)} in", style = MaterialTheme.typography.bodySmall, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                Text("-₹${"%.0f".format(totalExpense)} out", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !isIncome, onClick = { isIncome = false }, label = { Text("Expense") })
        FilterChip(selected = isIncome, onClick = { isIncome = true }, label = { Text("Income") })
    }
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        categories.forEach { cat ->
            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = labelInput,
            onValueChange = { labelInput = it },
            label = { Text("Item / Reason") },
            singleLine = true,
            modifier = Modifier.weight(1.3f).testTag("expense_label_input")
        )
        OutlinedTextField(
            value = amountInput,
            onValueChange = { amountInput = it },
            label = { Text("₹") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(0.7f).testTag("expense_amount_input")
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                val amt = amountInput.toDoubleOrNull() ?: 0.0
                if (labelInput.isBlank() || amt <= 0.0) {
                    onFeedback("Enter a valid reason and amount > 0")
                    return@Button
                }
                val next = listOf(
                    ExpenseEntry(
                        id = UUID.randomUUID().toString(),
                        label = labelInput.trim(),
                        amount = amt,
                        isIncome = isIncome,
                        category = category
                    )
                ) + entries
                entries = next
                PersonalProductivityPrefs.saveExpenses(context, next)
                labelInput = ""
                amountInput = ""
                onFeedback(if (isIncome) "Income added!" else "Expense logged!")
            },
            modifier = Modifier.weight(1f).height(48.dp).testTag("add_expense_button")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (isIncome) "Add Income" else "Add Expense")
        }
        OutlinedButton(
            onClick = {
                if (entries.isEmpty()) {
                    onFeedback("No entries to export yet")
                } else {
                    val csv = PersonalProductivityPrefs.buildExpensesSummaryCsv(entries)
                    SocialBridge.shareTextEverywhere(context, csv, "Export Expense CSV")
                }
            },
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Default.Share, contentDescription = "Export CSV", modifier = Modifier.size(18.dp))
        }
    }

    entries.take(10).forEach { e ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(e.label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Text("${e.category} • ${dateFmt.format(Date(e.timestampMs))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${if (e.isIncome) "+" else "-"}₹${"%.0f".format(e.amount)}",
                    fontWeight = FontWeight.Bold,
                    color = if (e.isIncome) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                )
                IconButton(onClick = {
                    val next = entries.filterNot { it.id == e.id }
                    entries = next
                    PersonalProductivityPrefs.saveExpenses(context, next)
                }) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete entry", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun HabitTrackerTab(onFeedback: (String) -> Unit) {
    val context = LocalContext.current
    var habits by remember { mutableStateOf(PersonalProductivityPrefs.loadHabits(context)) }
    var newHabitName by remember { mutableStateOf("") }
    val todayKey = remember { PersonalProductivityPrefs.todayDayKey() }
    val doneToday = habits.count { it.lastCompletedDay == todayKey }
    val progress = if (habits.isEmpty()) 0f else doneToday.toFloat() / habits.size.toFloat()

    Text("22. Daily Habit Streak Tracker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Today's Progress", fontWeight = FontWeight.Bold)
                Text("$doneToday / ${habits.size} done", fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp))
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = newHabitName,
            onValueChange = { newHabitName = it },
            label = { Text("New daily habit...") },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("habit_name_input")
        )
        IconButton(
            onClick = {
                if (newHabitName.isBlank()) {
                    onFeedback("Enter a habit name first")
                    return@IconButton
                }
                val updated = habits + com.example.data.HabitItem(UUID.randomUUID().toString(), newHabitName.trim())
                habits = updated
                PersonalProductivityPrefs.saveHabits(context, updated)
                newHabitName = ""
            }
        ) {
            Icon(Icons.Default.AddCircle, contentDescription = "Add habit", tint = MaterialTheme.colorScheme.primary)
        }
    }

    habits.forEach { h ->
        val checked = h.lastCompletedDay == todayKey
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (checked) Color(0xFF10B981).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = {
                        habits = PersonalProductivityPrefs.toggleHabitToday(context, h.id)
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        h.name,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Text("🔥 ${h.streak} day streak", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = {
                    val updated = habits.filterNot { it.id == h.id }
                    habits = updated
                    PersonalProductivityPrefs.saveHabits(context, updated)
                }) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete habit", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
