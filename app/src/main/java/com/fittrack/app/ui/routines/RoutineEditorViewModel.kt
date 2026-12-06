package com.fittrack.app.ui.routines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fittrack.app.data.entity.Exercise
import com.fittrack.app.data.entity.MuscleGroup
import com.fittrack.app.data.repository.ExerciseRepository
import com.fittrack.app.data.repository.RoutineItem
import com.fittrack.app.data.repository.RoutineRepository
import com.fittrack.app.data.repository.RoutineText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One exercise row in the routine editor. [key] is stable while the row moves. */
data class EditorRow(
    val key: Long,
    val exercise: Exercise,
    val sets: Int,
    val target: String,
    val restSeconds: Int? = null,
)

data class RoutineEditorState(
    val loaded: Boolean = false,
    val name: String = "",
    val description: String = "",
    val rows: List<EditorRow> = emptyList(),
    val saving: Boolean = false,
) {
    val canSave: Boolean get() = loaded && !saving && name.isNotBlank() && rows.isNotEmpty()
}

/** Create ([routineId] null) or edit one of the user's own routines. */
class RoutineEditorViewModel(
    private val routineRepository: RoutineRepository,
    private val exerciseRepository: ExerciseRepository,
    private val routineId: Long?,
) : ViewModel() {

    val isNew: Boolean get() = routineId == null

    private val _state = MutableStateFlow(RoutineEditorState())
    val state: StateFlow<RoutineEditorState> = _state

    /** What the form held when it opened, to tell whether anything changed. */
    private var original = RoutineEditorState(loaded = true)
    private var nextKey = 1L

    val hasChanges: Boolean
        get() {
            val now = _state.value
            return now.loaded && (
                now.name != original.name ||
                    now.description != original.description ||
                    now.rows != original.rows
                )
        }

    // Exercise picker: the library narrowed by search text and muscle group.
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query
    private val _group = MutableStateFlow<MuscleGroup?>(null)
    val group: StateFlow<MuscleGroup?> = _group

    val pickerExercises: StateFlow<List<Exercise>> =
        combine(exerciseRepository.getAllExercises(), _query, _group) { all, query, group ->
            val text = query.trim()
            all.filter { exercise ->
                (group == null || exercise.muscleGroup == group || exercise.secondaryMuscleGroup == group) &&
                    (text.isEmpty() || exercise.name.contains(text, ignoreCase = true))
            }.sortedBy { it.name.lowercase() }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            val existing = routineId?.let { routineRepository.getRoutineOnce(it) }
            val loadedState = if (existing == null) {
                RoutineEditorState(loaded = true)
            } else {
                val byId = exerciseRepository.getAllExercises().first().associateBy { it.id }
                val rows = existing.exercises.sortedBy { it.orderIndex }.mapNotNull { re ->
                    val exercise = byId[re.exerciseId] ?: return@mapNotNull null
                    EditorRow(nextKey++, exercise, re.suggestedSets, re.suggestedReps, re.restSeconds)
                }
                // A description that is just the muscle groups was filled in
                // for the user; leave the field empty so it follows the
                // exercises again on save.
                val auto = RoutineText.defaultDescription(rows.map { it.exercise.muscleGroup })
                RoutineEditorState(
                    loaded = true,
                    name = existing.routine.name,
                    description = existing.routine.description.takeIf { it != auto }.orEmpty(),
                    rows = rows,
                )
            }
            original = loadedState
            _state.value = loadedState
        }
    }

    fun setName(value: String) = _state.update { it.copy(name = value) }
    fun setDescription(value: String) = _state.update { it.copy(description = value) }
    fun setQuery(value: String) { _query.value = value }
    fun setGroup(value: MuscleGroup?) { _group.value = value }

    fun resetPicker() {
        _query.value = ""
        _group.value = null
    }

    /** Append the picked exercises, in the order they were ticked. */
    fun addExercises(exercises: List<Exercise>) = _state.update { state ->
        state.copy(
            rows = state.rows + exercises.map { exercise ->
                EditorRow(
                    key = nextKey++,
                    exercise = exercise,
                    sets = RoutineText.DEFAULT_SETS,
                    target = RoutineText.defaultTarget(exercise.trackingMode.usesReps),
                )
            }
        )
    }

    fun removeRow(key: Long) = _state.update { state ->
        state.copy(rows = state.rows.filter { it.key != key })
    }

    /** Move a row one place up ([delta] -1) or down (+1). */
    fun moveRow(key: Long, delta: Int) = _state.update { state ->
        val from = state.rows.indexOfFirst { it.key == key }
        val to = from + delta
        if (from < 0 || to !in state.rows.indices) return@update state
        val rows = state.rows.toMutableList()
        rows.add(to, rows.removeAt(from))
        state.copy(rows = rows)
    }

    fun changeSets(key: Long, delta: Int) = updateRow(key) {
        it.copy(sets = (it.sets + delta).coerceIn(RoutineText.MIN_SETS, RoutineText.MAX_SETS))
    }

    fun setTarget(key: Long, value: String) = updateRow(key) { it.copy(target = value.take(12)) }

    private fun updateRow(key: Long, change: (EditorRow) -> EditorRow) = _state.update { state ->
        state.copy(rows = state.rows.map { if (it.key == key) change(it) else it })
    }

    /** Save, then call [onSaved] with the routine id. */
    fun save(onSaved: (Long) -> Unit) {
        val now = _state.value
        if (!now.canSave) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = routineRepository.saveUserRoutine(
                routineId = routineId,
                name = now.name,
                description = now.description,
                items = now.rows.map {
                    RoutineItem(
                        exerciseId = it.exercise.id,
                        muscleGroup = it.exercise.muscleGroup,
                        sets = it.sets,
                        target = it.target,
                        restSeconds = it.restSeconds,
                    )
                },
            )
            _state.update { it.copy(saving = false) }
            if (id != null) onSaved(id)
        }
    }

    class Factory(
        private val routineRepository: RoutineRepository,
        private val exerciseRepository: ExerciseRepository,
        private val routineId: Long?,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            RoutineEditorViewModel(routineRepository, exerciseRepository, routineId) as T
    }
}
