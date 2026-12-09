package arbiter

import chisel3._
import chisel3.util._

/** AXI4 接口参数 */
case class AXI4Params(
  addrBits: Int = 32,
  dataBits: Int = 64,
  idBits:   Int = 4
) {
  require(addrBits > 0, "addrBits must be > 0")
  require(dataBits >= 8 && isPow2(dataBits), "dataBits must be a power of 2 and >= 8")
  require(idBits >= 1, "idBits must be >= 1")
  def strbBits: Int = dataBits / 8
}

class AXI4BundleAW(val p: AXI4Params) extends Bundle {
  val id     = UInt(p.idBits.W)
  val addr   = UInt(p.addrBits.W)
  val len    = UInt(8.W)
  val size   = UInt(3.W)
  val burst  = UInt(2.W)
  val lock   = Bool()
  val cache  = UInt(4.W)
  val prot   = UInt(3.W)
  val qos    = UInt(4.W)
  val region = UInt(4.W)
}

class AXI4BundleW(val p: AXI4Params) extends Bundle {
  val data = UInt(p.dataBits.W)
  val strb = UInt(p.strbBits.W)
  val last = Bool()
}

class AXI4BundleB(val p: AXI4Params) extends Bundle {
  val id   = UInt(p.idBits.W)
  val resp = UInt(2.W)
}

class AXI4BundleAR(val p: AXI4Params) extends Bundle {
  val id     = UInt(p.idBits.W)
  val addr   = UInt(p.addrBits.W)
  val len    = UInt(8.W)
  val size   = UInt(3.W)
  val burst  = UInt(2.W)
  val lock   = Bool()
  val cache  = UInt(4.W)
  val prot   = UInt(3.W)
  val qos    = UInt(4.W)
  val region = UInt(4.W)
}

class AXI4BundleR(val p: AXI4Params) extends Bundle {
  val id   = UInt(p.idBits.W)
  val data = UInt(p.dataBits.W)
  val resp = UInt(2.W)
  val last = Bool()
}

/** AXI4 Master 视角接口（Slave 视角使用 Flipped(new AXI4Bundle(p))） */
class AXI4Bundle(val p: AXI4Params) extends Bundle {
  val aw = Decoupled(new AXI4BundleAW(p))
  val w  = Decoupled(new AXI4BundleW(p))
  val b  = Flipped(Decoupled(new AXI4BundleB(p)))
  val ar = Decoupled(new AXI4BundleAR(p))
  val r  = Flipped(Decoupled(new AXI4BundleR(p)))
}
