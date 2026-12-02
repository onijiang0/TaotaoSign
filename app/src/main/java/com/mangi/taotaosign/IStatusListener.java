package com.mangi.taotaosign;
// 状态变化回调接口
public interface IStatusListener extends android.os.IInterface
{
  /** Default implementation for IStatusListener. */
  public static class Default implements com.mangi.taotaosign.IStatusListener
  {
    // 当 Shell 类型变化时调用 (type: "Root", "Shizuku", "None" ...)
    @Override public void onStatusChanged(java.lang.String type) throws android.os.RemoteException
    {
    }
    @Override
    public android.os.IBinder asBinder() {
      return null;
    }
  }
  /** Local-side IPC implementation stub class. */
  public static abstract class Stub extends android.os.Binder implements com.mangi.taotaosign.IStatusListener
  {
    /** Construct the stub at attach it to the interface. */
    @SuppressWarnings("this-escape")
    public Stub()
    {
      this.attachInterface(this, DESCRIPTOR);
    }
    /**
     * Cast an IBinder object into an com.mangi.taotaosign.IStatusListener interface,
     * generating a proxy if needed.
     */
    public static com.mangi.taotaosign.IStatusListener asInterface(android.os.IBinder obj)
    {
      if ((obj==null)) {
        return null;
      }
      android.os.IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
      if (((iin!=null)&&(iin instanceof com.mangi.taotaosign.IStatusListener))) {
        return ((com.mangi.taotaosign.IStatusListener)iin);
      }
      return new com.mangi.taotaosign.IStatusListener.Stub.Proxy(obj);
    }
    @Override public android.os.IBinder asBinder()
    {
      return this;
    }
    @Override public boolean onTransact(int code, android.os.Parcel data, android.os.Parcel reply, int flags) throws android.os.RemoteException
    {
      java.lang.String descriptor = DESCRIPTOR;
      if (code >= android.os.IBinder.FIRST_CALL_TRANSACTION && code <= android.os.IBinder.LAST_CALL_TRANSACTION) {
        data.enforceInterface(descriptor);
      }
      if (code == INTERFACE_TRANSACTION) {
        reply.writeString(descriptor);
        return true;
      }
      switch (code)
      {
        case TRANSACTION_onStatusChanged:
        {
          java.lang.String _arg0;
          _arg0 = data.readString();
          this.onStatusChanged(_arg0);
          reply.writeNoException();
          break;
        }
        default:
        {
          return super.onTransact(code, data, reply, flags);
        }
      }
      return true;
    }
    private static class Proxy implements com.mangi.taotaosign.IStatusListener
    {
      private android.os.IBinder mRemote;
      Proxy(android.os.IBinder remote)
      {
        mRemote = remote;
      }
      @Override public android.os.IBinder asBinder()
      {
        return mRemote;
      }
      public java.lang.String getInterfaceDescriptor()
      {
        return DESCRIPTOR;
      }
      // 当 Shell 类型变化时调用 (type: "Root", "Shizuku", "None" ...)
      @Override public void onStatusChanged(java.lang.String type) throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          _data.writeString(type);
          boolean _status = mRemote.transact(Stub.TRANSACTION_onStatusChanged, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
    }
    static final int TRANSACTION_onStatusChanged = (android.os.IBinder.FIRST_CALL_TRANSACTION + 0);
  }
  /** @hide */
  public static final java.lang.String DESCRIPTOR = "com.mangi.taotaosign.IStatusListener";
  // 当 Shell 类型变化时调用 (type: "Root", "Shizuku", "None" ...)
  public void onStatusChanged(java.lang.String type) throws android.os.RemoteException;
}
