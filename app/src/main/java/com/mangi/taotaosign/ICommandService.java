package com.mangi.taotaosign;
public interface ICommandService extends android.os.IInterface
{
  /** Default implementation for ICommandService. */
  public static class Default implements com.mangi.taotaosign.ICommandService
  {
    @Override public void executeCommand(java.lang.String command, com.mangi.taotaosign.ICallback callback) throws android.os.RemoteException
    {
    }
    @Override public void registerListener(com.mangi.taotaosign.IStatusListener listener) throws android.os.RemoteException
    {
    }
    @Override public void unregisterListener(com.mangi.taotaosign.IStatusListener listener) throws android.os.RemoteException
    {
    }
    @Override
    public android.os.IBinder asBinder() {
      return null;
    }
  }
  /** Local-side IPC implementation stub class. */
  public static abstract class Stub extends android.os.Binder implements com.mangi.taotaosign.ICommandService
  {
    /** Construct the stub at attach it to the interface. */
    @SuppressWarnings("this-escape")
    public Stub()
    {
      this.attachInterface(this, DESCRIPTOR);
    }
    /**
     * Cast an IBinder object into an com.mangi.taotaosign.ICommandService interface,
     * generating a proxy if needed.
     */
    public static com.mangi.taotaosign.ICommandService asInterface(android.os.IBinder obj)
    {
      if ((obj==null)) {
        return null;
      }
      android.os.IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
      if (((iin!=null)&&(iin instanceof com.mangi.taotaosign.ICommandService))) {
        return ((com.mangi.taotaosign.ICommandService)iin);
      }
      return new com.mangi.taotaosign.ICommandService.Stub.Proxy(obj);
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
        case TRANSACTION_executeCommand:
        {
          java.lang.String _arg0;
          _arg0 = data.readString();
          com.mangi.taotaosign.ICallback _arg1;
          _arg1 = com.mangi.taotaosign.ICallback.Stub.asInterface(data.readStrongBinder());
          this.executeCommand(_arg0, _arg1);
          reply.writeNoException();
          break;
        }
        case TRANSACTION_registerListener:
        {
          com.mangi.taotaosign.IStatusListener _arg0;
          _arg0 = com.mangi.taotaosign.IStatusListener.Stub.asInterface(data.readStrongBinder());
          this.registerListener(_arg0);
          reply.writeNoException();
          break;
        }
        case TRANSACTION_unregisterListener:
        {
          com.mangi.taotaosign.IStatusListener _arg0;
          _arg0 = com.mangi.taotaosign.IStatusListener.Stub.asInterface(data.readStrongBinder());
          this.unregisterListener(_arg0);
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
    private static class Proxy implements com.mangi.taotaosign.ICommandService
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
      @Override public void executeCommand(java.lang.String command, com.mangi.taotaosign.ICallback callback) throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          _data.writeString(command);
          _data.writeStrongInterface(callback);
          boolean _status = mRemote.transact(Stub.TRANSACTION_executeCommand, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
      @Override public void registerListener(com.mangi.taotaosign.IStatusListener listener) throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          _data.writeStrongInterface(listener);
          boolean _status = mRemote.transact(Stub.TRANSACTION_registerListener, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
      @Override public void unregisterListener(com.mangi.taotaosign.IStatusListener listener) throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          _data.writeStrongInterface(listener);
          boolean _status = mRemote.transact(Stub.TRANSACTION_unregisterListener, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
    }
    static final int TRANSACTION_executeCommand = (android.os.IBinder.FIRST_CALL_TRANSACTION + 0);
    static final int TRANSACTION_registerListener = (android.os.IBinder.FIRST_CALL_TRANSACTION + 1);
    static final int TRANSACTION_unregisterListener = (android.os.IBinder.FIRST_CALL_TRANSACTION + 2);
  }
  /** @hide */
  public static final java.lang.String DESCRIPTOR = "com.mangi.taotaosign.ICommandService";
  public void executeCommand(java.lang.String command, com.mangi.taotaosign.ICallback callback) throws android.os.RemoteException;
  public void registerListener(com.mangi.taotaosign.IStatusListener listener) throws android.os.RemoteException;
  public void unregisterListener(com.mangi.taotaosign.IStatusListener listener) throws android.os.RemoteException;
}
