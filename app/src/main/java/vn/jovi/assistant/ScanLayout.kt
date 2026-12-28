package vn.jovi.assistant

import kotlin.math.*

/** Use the line baselines for a quarter-turned scan. Preserve the engine order for upright,
 * mixed-orientation, overlapping and multi-column pages. */
internal object ScanLayout {
    data class Line(val text:String,val x:Int,val y:Int,val width:Int,val height:Int,val angle:Float)
    fun readingOrder(source:String, lines:List<Line>):String {
        if (lines.size !in 2..240 || lines.any { !it.angle.isFinite() || it.height<=0 || it.width<=0 }) return source
        fun quarter(angle:Float)=((angle/90f).roundToInt()%4+4)%4
        val orientation=quarter(lines.first().angle)
        if(orientation==0 || lines.any { quarter(it.angle)!=orientation || abs(it.angle/90f-(it.angle/90f).roundToInt())>.16f }) return source
        fun coordinate(l:Line):Int = when(orientation){1-> -l.x; 2-> -l.y; else->l.x}
        fun along(l:Line):Int = when(orientation){1-> l.y; 2-> -l.x; else-> -l.y}
        fun height(l:Line)=if(orientation==2) l.height else l.width
        fun width(l:Line)=if(orientation==2) l.width else l.height
        val rows=mutableListOf<MutableList<Line>>()
        for(line in lines.sortedBy(::coordinate)){
            val prev=rows.lastOrNull()?.firstOrNull()
            if(prev==null || coordinate(line)-coordinate(prev)>minOf(height(line),height(prev))*.45f) {
                rows.add(mutableListOf(line))
            } else rows.last().add(line)
        }
        val text=StringBuilder()
        for(row in rows){
            if(text.isNotEmpty())text.append('\n')
            var prior:Line?=null
            for(line in row.sortedBy(::along)) {
                if(prior!=null){
                    val gap=along(line)-along(prior)-(width(line)+width(prior))/2
                    if(gap>maxOf(height(line),height(prior))*2 || gap< -minOf(height(line),height(prior))/3) return source
                    text.append(' ')
                }
                text.append(line.text)
                prior=line
            }
        }
        return text.toString()
    }
}
