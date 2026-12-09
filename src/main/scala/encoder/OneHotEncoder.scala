package encoder

import chisel3._
import chisel3.util._

/** 任意位宽独热码编码器（width 位独热码 → log2Ceil(width) 位二进制） */
class OneHotEncoder(width: Int = 8) extends Module {
  require(width >= 1, "width must be >= 1")
  val outWidth = math.max(1, log2Ceil(width))

  val io = IO(new Bundle {
    val in  = Input(UInt(width.W))
    val out = Output(UInt(outWidth.W))
  })
  io.out := OHToUInt(io.in)
}

object OneHotEncoder extends App {
  VerilogGen.emit(new OneHotEncoder(width = 8), args)
}
