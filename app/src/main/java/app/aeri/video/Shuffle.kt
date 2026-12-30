package app.aeri.video

import org.json.JSONObject
import java.util.PriorityQueue

// A one-item cooldown avoids adjacent repeats whenever the distribution permits it.
internal fun spreadArtists(items:List<JSONObject>):List<JSONObject>{
    val groups=items.shuffled().groupBy{it.optString("channel").ifBlank{it.author.lowercase().ifBlank{it.id}}}
    val ready=PriorityQueue<ArrayDeque<JSONObject>>(compareByDescending{it.size})
    groups.values.forEach{ready.add(ArrayDeque(it))}
    return buildList{
        var previous:ArrayDeque<JSONObject>?=null
        while(ready.isNotEmpty()){
            val current=ready.remove()
            add(current.removeFirst())
            previous?.let{ready.add(it)}
            previous=current.takeIf{it.isNotEmpty()}
        }
        previous?.let{addAll(it)}
    }
}
